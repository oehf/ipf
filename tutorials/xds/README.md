# IPF XDS tutorial

An XDS.b document registry and document repository in one server, built on IPF's XDS components:

| Transaction | Actor      | Endpoint                                  |
|-------------|------------|-------------------------------------------|
| ITI-41      | Repository | Provide and Register Document Set-b       |
| ITI-43      | Repository | Retrieve Document Set                     |
| ITI-42      | Registry   | Register Document Set-b                   |
| ITI-18      | Registry   | Registry Stored Query                     |

The repository registers the metadata of an ITI-41 submission with the registry through ITI-42, as a
separate repository would. Both keep their data in memory.

## Build and run

1. run `mvn clean install assembly:single`
2. unzip `target/ipf-tutorials-xds-$VERSION-bin.zip`
3. run the extracted `startup.sh` or `startup.bat`

The server listens on port 9091, for example `http://localhost:9091/xds-iti18?wsdl`. Started with the
argument `secure`, it serves TLS with the certificate in `keystore` (password `changeit`), and the
repository registers with the registry over TLS as well.

Every endpoint logs the SOAP messages it sends and receives (CXF's `LoggingFeature`, under
`org.apache.cxf.services`).

## Structure

The code is packaged by IHE actor. Registry and repository never refer to each other; they only meet over
ITI-42.

```
registry            RegistryRouteBuilder, RegistryService (ITI-42), StoredQueryService (ITI-18)
registry.model      the submission and query being processed, and the changes a submission makes
registry.store      MetadataStore and its in-memory implementation
registry.search     searches in the metadata store; sorting, paging and projection of query results
registry.authz      authorization of query results
registry.patient    the patients the registry accepts submissions for
repository          RepositoryRouteBuilder, RepositoryService (ITI-41, ITI-43)
repository.store    DocumentStore and its in-memory implementation
```

Camel is confined to the two route builders. A route validates the request, calls its service and
validates the response; everything else is plain Java and is tested without Camel. `ArchitectureTest`
keeps it that way, and keeps the two actors apart.

Some behavior worth knowing:

- A registration is all or nothing. The registry checks a submission completely and collects what it adds
  and changes; the metadata store then writes all of it under a lock, so a query never sees half a
  submission.
- A document submitted again is registered once, provided it is identical (same patient, hash and size).
  The new submission refers to the registered entry.
- A submission sent again identically is accepted and changes nothing, so a client may safely retry one
  whose response it did not receive.
- A submission may refer to its own entries: replacing a document also deprecates an addendum to it that
  arrives in the same submission, and the replacement joins a folder the same submission puts the replaced
  document into.
- The metadata store shares no objects with requests or responses; a stored entry changes only by a
  registration.
- If the registry rejects a Provide and Register, or cannot be reached, the repository removes the documents
  it stored for it. A document is never overwritten.
- A retrieval answers each requested document on its own: success, partial success or failure.
- Stored queries are dispatched by the query model's visitor. A query the registry does not support is
  answered with `XDSUnknownStoredQuery`.
- An association must refer to entries that are in the submission or registered already, and a deprecated
  document cannot be replaced, transformed or appended to.
- ITI-18 supports ordering and paging (`$XDSSortOrder`, `startIndex`, `maxResults`) and authorizes every
  result against a decision point.

## Extension points

These are wired in `src/main/resources/context.xml`, each with a demo implementation that a real
deployment would replace:

| Interface                    | Demo implementation     | A real deployment would...                                      |
|------------------------------|-------------------------|-----------------------------------------------------------------|
| `MetadataStore`              | `InMemoryMetadataStore` | persist the metadata                                            |
| `DocumentStore`              | `InMemoryDocumentStore` | persist the documents                                           |
| `KnownPatients`              | `DemoKnownPatients`     | know the patients from a patient identity feed (ITI-8, ITI-44)  |
| `AuthorizationDecisionPoint` | `DemoDecisionPoint`     | evaluate consent per document and requestor                     |

`DemoKnownPatients` knows every patient except those configured as unknown (`1111111^^^&1.3&ISO`), so that
the `XDSUnknownPatientId` error can be tried out.

## Limitations

- The requestor that query results are authorized against is taken from a `requestor` message header, which
  any client can set. A real registry takes it from the XUA assertion of the transaction.
- Associations are returned unfiltered by authorization, even when they point at a document the requestor
  may not see.
- Updating and deleting metadata and documents (ITI-57, ITI-62, ITI-86) is not supported.
- Of the ITI-18 stored queries, `GetAll` and `FindDocumentsByReferenceId` are not supported, nor are the
  multi-patient queries (ITI-51), the query by title, the subscription queries (ITI-52) and the pharmacy
  queries (PHARM-1). They are answered with `XDSUnknownStoredQuery`.
- Concurrent submissions are not coordinated. Two registrations at the same time may both pass the
  registry's checks, for example with the same unique ID. If two submissions of the same document arrive
  at the same time and the registry rejects the one that stored it, the document is removed although the
  other submission registered it. A production registry and repository run the checks and the write in one
  transaction, or rely on unique constraints of their database.
