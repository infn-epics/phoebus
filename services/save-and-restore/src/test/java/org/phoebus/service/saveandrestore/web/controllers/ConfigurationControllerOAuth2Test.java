/*
 * Copyright (C) 2026 European Spallation Source ERIC.
 *
 */

package org.phoebus.service.saveandrestore.web.controllers;

import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.phoebus.applications.saveandrestore.model.Configuration;
import org.phoebus.applications.saveandrestore.model.ConfigurationData;
import org.phoebus.applications.saveandrestore.model.Node;
import org.phoebus.service.saveandrestore.persistence.dao.NodeDAO;
import org.phoebus.service.saveandrestore.web.config.ControllersTestConfig;
import org.phoebus.service.saveandrestore.web.config.WebSecurityConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;

import static org.mockito.Mockito.when;
import static org.phoebus.service.saveandrestore.web.controllers.BaseController.JSON;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * With <code>oauth2.enabled=true</code> a client may save either with user name and password (Basic) or with a
 * Bearer token. The identity provider is a local HTTP server publishing the key the test tokens are signed with.
 */
@SpringBootTest(classes = {ControllersTestConfig.class, WebSecurityConfig.class},
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {"spring.main.allow-bean-definition-overriding=true",
                "oauth2.enabled=true", "oauth2.realm=test", "oauth2.claimsName=preferred_username"})
@TestPropertySource(locations = "classpath:test_application.properties")
public class ConfigurationControllerOAuth2Test {

    private static final String KEY_ID = "test-key";
    private static final KeyPair KEY_PAIR = Keys.keyPairFor(SignatureAlgorithm.RS256);
    private static HttpServer identityProvider;

    @Autowired
    private NodeDAO nodeDAO;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private String userAuthorization;

    private MockMvc mockMvc;

    @DynamicPropertySource
    static void startIdentityProvider(DynamicPropertyRegistry registry) throws Exception {
        RSAPublicKey key = (RSAPublicKey) KEY_PAIR.getPublic();
        String jwks = "{\"keys\":[{\"kty\":\"RSA\",\"use\":\"sig\",\"alg\":\"RS256\",\"kid\":\"" + KEY_ID
                + "\",\"n\":\"" + encode(key.getModulus()) + "\",\"e\":\"" + encode(key.getPublicExponent()) + "\"}]}";
        identityProvider = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        identityProvider.createContext("/", exchange -> {
            boolean discovery = exchange.getRequestURI().getPath().endsWith("/.well-known/openid-configuration");
            byte[] body = (discovery ? "{\"jwks_uri\":\"" + issuer() + "/certs\"}" : jwks).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        identityProvider.start();
        registry.add("oauth2.issueUri", ConfigurationControllerOAuth2Test::issuer);
    }

    @AfterAll
    static void stopIdentityProvider() {
        identityProvider.stop(0);
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
    }

    @Test
    public void testSaveWithPassword() throws Exception {
        mockMvc.perform(save(userAuthorization)).andExpect(status().isOk());
    }

    @Test
    public void testSaveWithWrongPassword() throws Exception {
        String wrong = "Basic " + Base64.getEncoder().encodeToString("user:wrong".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(save(wrong)).andExpect(status().isUnauthorized());
    }

    @Test
    public void testSaveWithToken() throws Exception {
        mockMvc.perform(save("Bearer " + token(KEY_PAIR))).andExpect(status().isOk());
    }

    @Test
    public void testSaveWithTokenSignedByAnotherKey() throws Exception {
        mockMvc.perform(save("Bearer " + token(Keys.keyPairFor(SignatureAlgorithm.RS256)))).andExpect(status().isUnauthorized());
    }

    @Test
    public void testSaveWithoutLogin() throws Exception {
        mockMvc.perform(save(null)).andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder save(String authorization) throws Exception {
        Configuration configuration = new Configuration();
        configuration.setConfigurationNode(Node.builder().build());
        ConfigurationData configurationData = new ConfigurationData();
        configurationData.setPvList(Collections.emptyList());
        configuration.setConfigurationData(configurationData);
        when(nodeDAO.createConfiguration(Mockito.anyString(), Mockito.any(Configuration.class))).thenReturn(configuration);

        MockHttpServletRequestBuilder request = put("/config?parentNodeId=a")
                .contentType(JSON).content(objectMapper.writeValueAsString(configuration));
        return authorization == null ? request : request.header(HttpHeaders.AUTHORIZATION, authorization);
    }

    private static String token(KeyPair signer) {
        return Jwts.builder().setHeaderParam("kid", KEY_ID)
                .setIssuer(issuer()).setSubject("someone").claim("preferred_username", "someone")
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(signer.getPrivate()).compact();
    }

    private static String issuer() {
        return "http://localhost:" + identityProvider.getAddress().getPort() + "/realms/test";
    }

    private static String encode(BigInteger value) {
        byte[] bytes = value.toByteArray();
        int skip = bytes[0] == 0 ? 1 : 0;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOfRange(bytes, skip, bytes.length));
    }
}
