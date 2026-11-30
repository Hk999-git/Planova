package com.hari.aiprojectmanager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RequirementBacklogTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String GEMINI_URL = "https://gemini.example/v1beta/models/test-model:generateContent";
    private static final String REQUEST = """
            {"projectName":"Planova","requirement":"Managers can assign work."}
            """;
    private static final WorkspaceAccount MANAGER = new WorkspaceAccount("manager", "Manager", null);
    private final RequirementRepository requirements = mock(RequirementRepository.class);
    private MockRestServiceServer gemini;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        RestClient.Builder client = RestClient.builder().baseUrl("https://gemini.example/v1beta");
        gemini = MockRestServiceServer.bindTo(client).build();
        var service = new AiRequirementService("test-key", "test-model", client.build());
        mvc = MockMvcBuilders.standaloneSetup(new RequirementController(service, requirements)).build();
    }

    @Test
    void returnsStructuredBacklogWithRosterAssignment() throws Exception {
        String draft = """
                {
                  "epics": [{
                    "title": "Task Assignment",
                    "stories": [{
                      "title": "Assign work",
                      "description": "As a manager, I want to assign work, so that ownership is clear.",
                      "acceptanceCriteria": ["The saved task displays its assignee."],
                      "tasks": [{
                        "title": "Write assignment tests",
                        "description": "Cover the assignment flow.",
                        "requiredRole": "TESTER",
                        "requiredSkill": "Integration testing"
                      }]
                    }]
                  }],
                  "clarificationQuestions": ["Can a task have multiple assignees?"]
                }
                """;
        gemini.expect(requestTo(GEMINI_URL))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(jsonPath("$.contents[0].parts[0].text")
                        .value("Project name:\nPlanova\n\nBusiness requirement:\nManagers can assign work."))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.responseJsonSchema.properties.epics"
                        + ".items.properties.stories.items.properties.tasks").exists())
                .andRespond(withSuccess(geminiResponse(draft), MediaType.APPLICATION_JSON));

        var result = mvc.perform(post("/api/requirements/analyze")
                        .sessionAttr(WorkspaceAccount.SESSION_KEY, MANAGER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST))
                .andExpect(status().isOk())
                .andReturn();
        var response = JSON.readTree(result.getResponse().getContentAsString());
        var backlog = JSON.readTree(response.path("analysis").asString());
        var epic = backlog.at("/epics/0");
        var story = epic.at("/stories/0");
        var task = story.at("/tasks/0");

        assertThat(response.path("projectName").asString()).isEqualTo("Planova");
        assertThat(epic.path("title").asString()).isEqualTo("Task Assignment");
        assertThat(story.path("title").asString()).isEqualTo("Assign work");
        assertThat(story.at("/acceptanceCriteria/0").asString()).isEqualTo("The saved task displays its assignee.");
        assertThat(task.path("title").asString()).isEqualTo("Write assignment tests");
        assertThat(task.path("requiredRole").asString()).isEqualTo("TESTER");
        assertThat(task.path("assigneeName").asString()).isEqualTo("Arpita");
        assertThat(backlog.at("/clarificationQuestions/0").asString()).isEqualTo("Can a task have multiple assignees?");
        gemini.verify();
        verifyNoInteractions(requirements);
    }

    @Test
    void rejectsBlankRequirementBeforeCallingGemini() throws Exception {
        mvc.perform(post("/api/requirements/analyze")
                        .sessionAttr(WorkspaceAccount.SESSION_KEY, MANAGER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"projectName":"Planova","requirement":"  "}
                                """))
                .andExpect(status().isBadRequest());
        gemini.verify();
        verifyNoInteractions(requirements);
    }

    @Test
    void rejectsDraftWithMissingBacklogFields() throws Exception {
        gemini.expect(requestTo(GEMINI_URL))
                .andRespond(withSuccess(geminiResponse("{\"epics\":[]}"), MediaType.APPLICATION_JSON));

        mvc.perform(post("/api/requirements/analyze")
                        .sessionAttr(WorkspaceAccount.SESSION_KEY, MANAGER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST))
                .andExpect(status().isBadGateway());
        gemini.verify();
    }

    @Test
    void reportsGeminiUnavailability() throws Exception {
        gemini.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        mvc.perform(post("/api/requirements/analyze")
                        .sessionAttr(WorkspaceAccount.SESSION_KEY, MANAGER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST))
                .andExpect(status().isServiceUnavailable());
        gemini.verify();
    }

    private static String geminiResponse(String draft) {
        return JSON.writeValueAsString(Map.of("candidates", List.of(Map.of(
                "finishReason", "STOP",
                "content", Map.of("parts", List.of(
                        Map.of("thought", true, "text", "internal notes"),
                        Map.of("text", draft)))))));
    }
}
