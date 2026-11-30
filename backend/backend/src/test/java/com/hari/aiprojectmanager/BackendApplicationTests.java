package com.hari.aiprojectmanager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static com.hari.aiprojectmanager.WorkItem.Status.BLOCKED;
import static com.hari.aiprojectmanager.WorkItem.Status.TO_DO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:planova-tests;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "GEMINI_API_KEY="
})
class BackendApplicationTests {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequirementRepository requirements;

    @Autowired
    private WorkItemRepository workItems;

    @Autowired
    private TaskStatusChangeRepository history;

    @Test
    void persistsBlockedStatusAndHistory() throws Exception {
        var requirement = new Requirement();
        requirement.setProjectName("Planova");
        requirement.setDescription("Track blocked work");
        requirements.save(requirement);

        var task = new WorkItem();
        task.setTitle("Configure test environment");
        task.setType(WorkItem.Type.TASK);
        task.setRequirement(requirement);
        long taskId = workItems.save(task).getId();

        var manager = new WorkspaceAccount("manager", "Manager", null);
        MockMvcBuilders.webAppContextSetup(context).build()
                .perform(patch("/api/work-items/{id}/status", taskId)
                        .sessionAttr(WorkspaceAccount.SESSION_KEY, manager)
                        .header("X-Workspace-Request", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"BLOCKED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        assertThat(workItems.findById(taskId).orElseThrow().getStatus()).isEqualTo(BLOCKED);
        assertThat(history.findByTask_IdOrderByIdDesc(taskId)).singleElement().satisfies(change -> {
            assertThat(change.previousStatus()).isEqualTo(TO_DO);
            assertThat(change.status()).isEqualTo(BLOCKED);
        });
    }

}
