package com.localflow.domain.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "localflow.auth.required=true",
        "localflow.auth.jwt-secret=localflow-auth-integration-test-secret-at-least-32-bytes"
})
@AutoConfigureMockMvc
class AuthOwnershipIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void separatesProjectsByAuthenticatedUser() throws Exception {
        String firstToken = register("first@localflow.test", "첫 사용자");
        String projectBody = mockMvc.perform(post("/api/projects")
                        .header("Authorization", "Bearer " + firstToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"first-project\",\"description\":null}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String projectId = objectMapper.readTree(projectBody).path("data").path("id").asText();

        String secondToken = register("second@localflow.test", "둘째 사용자");
        mockMvc.perform(get("/api/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + secondToken))
                .andExpect(status().isNotFound());

        String secondProjects = mockMvc.perform(get("/api/projects")
                        .header("Authorization", "Bearer " + secondToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(secondProjects).path("data").size()).isZero();

        mockMvc.perform(get("/api/projects/{projectId}", projectId)
                        .header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk());
    }

    private String register(String email, String name) throws Exception {
        String body = objectMapper.writeValueAsString(new Registration(email, name, "password123"));
        String response = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode data = objectMapper.readTree(response).path("data");
        return data.path("accessToken").asText();
    }

    private record Registration(String email, String displayName, String password) {
    }
}
