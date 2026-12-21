/*
 * Copyright 2009 the original author or authors.
 * 
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *     
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.openehealth.ipf.commons.ihe.ws.server;

import jakarta.security.auth.message.config.AuthConfigFactory;
import jakarta.servlet.ServletContext;
import org.apache.catalina.Wrapper;
import org.apache.catalina.authenticator.jaspic.AuthConfigFactoryImpl;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.webresources.StandardRoot;
import org.apache.tomcat.util.net.SSLHostConfig;
import org.apache.tomcat.util.net.SSLHostConfigCertificate;
import org.openehealth.ipf.commons.ihe.core.ClientAuthType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.context.ContextLoaderListener;

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A servlet server based on the embedded Tomcat.
 * <p>
 * Note: any exceptions thrown are treated as assertion failures.
 * @author Jens Riemschneider
 */
public class TomcatServer extends ServletServer {
    private static final Logger log = LoggerFactory.getLogger(TomcatServer.class);

    private static final AtomicInteger SERVLET_COUNTER = new AtomicInteger(0);
    private Tomcat embedded;
    private Wrapper wrapper;
    private ServletContext servletContext;

    @Override
    public void start() {
        embedded = new Tomcat();
        AuthConfigFactory.setFactory(new AuthConfigFactoryImpl());

        var context = embedded.addContext(getContextPath(), "/");
        context.addParameter("contextConfigLocation", getContextResource());
        context.addApplicationListener(ContextLoaderListener.class.getName());
        context.addServletContainerInitializer((c, ctx) -> servletContext = ctx, null);
        if (context.getResources() == null) {
            context.setResources(new StandardRoot());
        }
        context.getResources().setReadOnly(true);
        embedded.getHost().setAppBase("");

        // Each servlet should get an unique name, otherwise all servers will reuse
        // one and the same servlet instance.  Note that name clashes with servlets
        // created somewhere else are still possible.
        var servletName = getServletName() == null ?
                "ipf-servlet-" + SERVLET_COUNTER.getAndIncrement() :
                getServletName();

        wrapper = context.createWrapper();
        wrapper.setName(servletName);
        wrapper.setServletClass(getServlet().getClass().getName());

        for (var parameters : getInitParameters().entrySet()) {
            wrapper.addInitParameter(parameters.getKey(), parameters.getValue());
        }

        context.addChild(wrapper);
        context.addServletMappingDecoded(getServletPath(), servletName);

        /*
        VirtualWebappLoader loader = new VirtualWebappLoader(this.getClass().getClassLoader());
        loader.setVirtualClasspath(System.getProperty("java.class.path"));
        context.setLoader(loader);
        */
        var connector = embedded.getConnector();
        connector.setPort(getPort());
        if (isSecure()) {
            connector.setSecure(true);
            connector.setScheme("https");
            connector.setProperty("SSLEnabled", "true");
            // Tomcat no longer accepts keystoreFile & co. as connector attributes; TLS is configured
            // per SSLHostConfig, and the connector refuses to start without one
            var sslHostConfig = new SSLHostConfig();
            sslHostConfig.setTruststoreFile(absolute(getTruststoreFile()));
            sslHostConfig.setTruststorePassword(getTruststorePass());
            if (getClientAuthType() == ClientAuthType.MUST) {
                sslHostConfig.setCertificateVerification("required");
            } else if (getClientAuthType() == ClientAuthType.WANT) {
                sslHostConfig.setCertificateVerification("optional");
            }
            var certificate = new SSLHostConfigCertificate(sslHostConfig, SSLHostConfigCertificate.Type.UNDEFINED);
            certificate.setCertificateKeystoreFile(absolute(getKeystoreFile()));
            certificate.setCertificateKeystorePassword(getKeystorePass());
            sslHostConfig.addCertificate(certificate);
            connector.addSslHostConfig(sslHostConfig);
        }

        try {
            embedded.start();
            wrapper.allocate();
            log.info("Started embedded Tomcat server");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    /**
     * Tomcat resolves a relative path against its own base directory, not the working directory as the
     * other servers do, so a relative store file is made absolute here.
     */
    private static String absolute(String file) {
        return file == null ? null : new File(file).getAbsolutePath();
    }

    @Override
    public ServletContext getServletContext() {
        return servletContext;
    }

    @Override
    public void stop() {
        if (embedded != null) {
            try {
                wrapper.deallocate(getServlet());
                embedded.stop();
                log.info("Stopped embedded Tomcat server");
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }
    }
}
