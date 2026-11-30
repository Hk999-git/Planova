package com.hari.aiprojectmanager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static com.hari.aiprojectmanager.WorkItem.Status.DONE;
import static com.hari.aiprojectmanager.WorkItem.Status.IN_PROGRESS;
import static com.hari.aiprojectmanager.WorkItem.Status.TO_DO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WorkItemStatusTests {

    private static final long TASK_ID = 42L;
    private static final WorkspaceAccount MANAGER = new WorkspaceAccount("manager", "Manager", null);
    private static final WorkspaceAccount ASSIGNEE =
            new WorkspaceAccount("developer1", "Developer 1", TeamMember.DEVELOPER_1);
    private final WorkItemRepository workItems = mock(WorkItemRepository.class);
    private final TaskStatusChangeRepository history = mock(TaskStatusChangeRepository.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new WorkItemController(
            workItems, mock(RequirementRepository.class), mock(TaskCommentRepository.class), history)).build();
    private WorkItem task;

    @BeforeEach
    void setUp() {
        task = new WorkItem();
        ReflectionTestUtils.setField(task, "id", TASK_ID);
        task.setType(WorkItem.Type.TASK);
        task.setTitle("Implement assignment");
        task.setRequirement(new Requirement());
        task.setAssignee(ASSIGNEE.member());
    }

    @ParameterizedTest
    @EnumSource(value = WorkItem.Status.class, names = {"IN_PROGRESS", "BLOCKED"})
    void updatesTaskAndRecordsStatusTransition(WorkItem.Status newStatus) throws Exception {
        when(workItems.findForUpdateById(TASK_ID)).thenReturn(Optional.of(task));

        updateStatus(MANAGER, """
                {"status":"%s"}
                """.formatted(newStatus))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(newStatus.name()));

        assertThat(task.getStatus()).isEqualTo(newStatus);
        var change = savedChange();
        assertThat(change.taskId()).isEqualTo(TASK_ID);
        assertThat(change.previousStatus()).isEqualTo(TO_DO);
        assertThat(change.status()).isEqualTo(newStatus);
        assertThat(change.completedBy()).isNull();
    }

    @Test
    void creditsAssigneeForTheirOwnCompletion() throws Exception {
        task.setStatus(IN_PROGRESS);
        when(workItems.findForUpdateById(TASK_ID)).thenReturn(Optional.of(task));

        updateStatus(ASSIGNEE, """
                {"status":"DONE","completedBy":"DEVELOPER_2"}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DONE"));

        assertThat(task.getStatus()).isEqualTo(DONE);
        var change = savedChange();
        assertThat(change.previousStatus()).isEqualTo(IN_PROGRESS);
        assertThat(change.status()).isEqualTo(DONE);
        assertThat(change.completedBy()).isEqualTo(ASSIGNEE.member());
    }

    @Test
    void repeatingSameStatusDoesNotDuplicateHistory() throws Exception {
        when(workItems.findForUpdateById(TASK_ID)).thenReturn(Optional.of(task));

        updateStatus(MANAGER, """
                {"status":"TO_DO"}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("TO_DO"));

        verifyNoInteractions(history);
    }

    @Test
    void unrelatedMemberCannotUpdateTask() throws Exception {
        var otherMember = new WorkspaceAccount("developer2", "Developer 2", TeamMember.DEVELOPER_2);
        when(workItems.findForUpdateById(TASK_ID)).thenReturn(Optional.of(task));

        updateStatus(otherMember, """
                {"status":"DONE"}
                """).andExpect(status().isNotFound());

        assertThat(task.getStatus()).isEqualTo(TO_DO);
        verifyNoInteractions(history);
    }

    @Test
    void missingStatusDoesNotTouchRepositories() throws Exception {
        updateStatus(MANAGER, "{}").andExpect(status().isBadRequest());

        verifyNoInteractions(workItems, history);
    }

    private ResultActions updateStatus(WorkspaceAccount account, String body) throws Exception {
        return mvc.perform(patch("/api/work-items/{id}/status", TASK_ID)
                .sessionAttr(WorkspaceAccount.SESSION_KEY, account)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private TaskStatusChange savedChange() {
        var change = ArgumentCaptor.forClass(TaskStatusChange.class);
        verify(history).save(change.capture());
        return change.getValue();
    }
}
