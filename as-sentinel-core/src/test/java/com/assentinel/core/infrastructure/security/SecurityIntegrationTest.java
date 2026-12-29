package com.assentinel.core.infrastructure.security;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:security-integration-test;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver"
})
@AutoConfigureMockMvc
class SecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountService userAccountService;

    @Test
    void scopesProjectsByMembershipAndEnforcesViewerRole() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String ownerName = "owner" + suffix;
        String viewerName = "viewer" + suffix;
        userAccountService.createUser(ownerName, "correct horse battery", GlobalRole.USER);
        userAccountService.createUser(viewerName, "correct horse battery", GlobalRole.USER);

        mockMvc.perform(get("/api/v1/projects"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk());

        String ownerToken = login(ownerName, "correct horse battery");
        String viewerToken = login(viewerName, "correct horse battery");

        MvcResult createdProject = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Private project",
                                  "repositoryUrl": "https://github.com/example/private-project"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String projectId = JsonPath.read(createdProject.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(get("/api/v1/projects")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(post("/api/v1/projects/{id}/members", projectId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + viewerName + "\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/projects/{id}", projectId)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/projects/{id}/scan-config", projectId)
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "extensions": [".py"],
                                  "exclusions": [],
                                  "topKRules": 3,
                                  "scoreThreshold": 0.35
                                }
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyAdminsCanProvisionUsersAndInvalidCredentialsAreRejected() throws Exception {
        String username = "member" + UUID.randomUUID().toString().substring(0, 8);
        userAccountService.createUser(username, "correct horse battery", GlobalRole.USER);
        String boundaryPassword = "x".repeat(72);
        String boundaryUsername = "boundary" + UUID.randomUUID().toString().substring(0, 8);
        userAccountService.createUser(boundaryUsername, boundaryPassword, GlobalRole.USER);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"incorrect password\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + boundaryUsername + "\",\"password\":\""
                                + boundaryPassword + "extra\"}"))
                .andExpect(status().isUnauthorized());

        String token = login(username, "correct horse battery");
        mockMvc.perform(post("/api/v1/audits")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"directoryPath\":\"/workspace/project\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "unauthorized-user",
                                  "password": "correct horse battery",
                                  "role": "USER"
                                }
                                """))
                .andExpect(status().isForbidden());

        String adminName = "admin" + UUID.randomUUID().toString().substring(0, 8);
        String provisionedName = "newuser" + UUID.randomUUID().toString().substring(0, 8);
        userAccountService.createUser(adminName, "correct horse battery", GlobalRole.ADMIN);
        String adminToken = login(adminName, "correct horse battery");
        mockMvc.perform(post("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "%s",
                                  "password": "another correct horse",
                                  "role": "USER"
                                }
                                """.formatted(provisionedName)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value(provisionedName))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String response = result.getResponse().getContentAsString();
        String tokenType = JsonPath.read(response, "$.tokenType");
        Integer expiresIn = JsonPath.read(response, "$.expiresIn");
        String accessToken = JsonPath.read(response, "$.accessToken");
        assertThat(tokenType).isEqualTo("Bearer");
        assertThat(expiresIn).isEqualTo(900);
        return accessToken;
    }
}
