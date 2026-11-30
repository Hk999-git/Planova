# Planova

Planova is a project management workspace that turns a plain-text business requirement into a backlog. A project manager uses Google Gemini to generate an editable draft, reviews it, and saves it as epics, user stories, and tasks. The team then tracks the work on a Kanban board, collaborates through task comments, and uses status history to see progress.

## User flow

1. **Sign in.** The project manager opens the full workspace. Team members see their own assigned tasks and the tasks they contribute to.
2. **Enter a requirement.** Open **Requirements**, enter a project name, and type the requirement or load a `.txt` file. The manager can also save the requirement directly for manual planning.
3. **Generate and review.** Select **Generate with AI**. The draft includes epics, stories, tasks, acceptance criteria, clarification questions, and suggested assignees. Review and edit the draft before saving.
4. **Save the backlog.** Select **Save draft to board**. Planova saves the requirement and work item hierarchy together. Java assignment rules match tasks to roster members using role, skill, and the number of tasks already assigned within the draft.
5. **Manage delivery.** The manager can update assignments and designate a contributor. People with task access can update task details, add comments, and move work between **To Do**, **In Progress**, **In Review**, **Blocked**, and **Done**.
6. **Review progress.** The manager can see team workload, completion activity, and a burndown chart based on saved task status changes.

## Architecture and tech stack

```mermaid
flowchart TD
    U["Project manager and team members"] --> F["React + Vite workspace"]
    F <-->|"REST API · JSON · session cookie"| B["Spring Boot MVC · Java 21"]
    B <-->|"Spring Data JPA → Hibernate → JDBC"| D[("MySQL")]
    B <-->|"HTTPS · structured JSON"| G["Google Gemini API"]
```

| Layer | Technology | Responsibility |
| --- | --- | --- |
| Frontend | React, Vite, JavaScript, CSS | Requirements form, draft editor, task dashboard, Kanban board, team workload, and reports |
| Backend | Java 21, Spring Boot MVC, Maven | REST endpoints, session and role checks, draft validation, assignment rules, and task updates |
| Persistence | Spring Data JPA, Hibernate, MySQL Connector/J | Maps Java entities to MySQL tables and runs queries and transactions |
| Database | MySQL | Stores requirements, work items, task comments, and task status history |
| AI integration | Google Gemini API, Spring `RestClient` | Generates a draft in the JSON structure expected by Planova |
| Backend tests | JUnit 5, Spring MockMvc, Mockito, H2 | Covers backlog generation, status and access rules, and saved status history |

**Example data flow.** When a user changes a task status, React sends `PATCH /api/work-items/{id}/status`. Spring Boot checks the session and task access, then updates the task and writes its status history in one transaction. Hibernate sends the SQL to MySQL through JDBC. Spring Boot returns the updated task as JSON and React updates the board. Reports read the persisted history.

## Where the Gemini API key is used

1. React sends the project name and requirement text to `POST /api/requirements/analyze`.
2. [`RequirementController.java`](backend/backend/src/main/java/com/hari/aiprojectmanager/RequirementController.java) checks manager access and validates the request.
3. [`AiRequirementService.java`](backend/backend/src/main/java/com/hari/aiprojectmanager/AiRequirementService.java) reads `GEMINI_API_KEY` from the Spring Boot environment. Its server-side HTTP request sends the key in the `x-goog-api-key` header and includes the requirement text and the expected JSON schema.
4. The backend validates the returned draft, adds suggested assignees, and returns it to React. The manager saves it separately through `POST /api/work-items/draft`.

Create a Gemini API key in [Google AI Studio](https://aistudio.google.com/apikey). Add it to the **backend** launch environment. Keep real keys and passwords out of Git, frontend code, and shared run configurations. Use sample requirements for demos because **Generate with AI** sends the project name and requirement text to Google's Gemini API.

## Run locally

### 1. Install the prerequisites

- **JDK 21**
- **Node.js** 20.19+ on the 20.x line, or 22.12 or later, with npm
- **MySQL** running on port `3306`
- A Gemini API key for AI generation

The repository includes the Maven wrapper and a frontend package lockfile.

### 2. Set up the database

Connect to MySQL and create the schema:

```sql
CREATE DATABASE IF NOT EXISTS ai_project_manager;
```

Use a MySQL account with access to this schema and permission to create and update its tables. Spring Boot reads the connection URL from [`application.properties`](backend/backend/src/main/resources/application.properties). For local development, Hibernate creates or updates the tables when the backend starts. For an existing Planova schema from before the Blocked status, use the [Blocked status migration](backend/db-migrations/001-add-blocked-status.sql) against `ai_project_manager`.

### 3. Configure and start the backend

In IntelliJ, open **Run → Edit Configurations**, select the Spring Boot run configuration for `BackendApplication`, and add these values under **Environment variables**. If starting from a terminal, set the same variables in that terminal before launching Maven.

| Variable | Value |
| --- | --- |
| `DB_USERNAME` | Your MySQL username |
| `DB_PASSWORD` | Your MySQL password |
| `GEMINI_API_KEY` | Your Google Gemini API key |
| `GEMINI_MODEL` | Optional model override. The code defaults to `gemini-3.5-flash-lite`. |
| `APP_PASSWORD_MANAGER` | A local password you choose for the `manager` account |

Set the password variables below for any additional accounts you want to use. Use the **sign-in username** in the browser and the password you set for that account.

| Sign-in username | Password variable |
| --- | --- |
| `developer_1` | `APP_PASSWORD_DEVELOPER_1` |
| `developer_2` | `APP_PASSWORD_DEVELOPER_2` |
| `reporting_1` | `APP_PASSWORD_REPORTING_1` |
| `tester_1` | `APP_PASSWORD_TESTER_1` |
| `tester_2` | `APP_PASSWORD_TESTER_2` |

Run `BackendApplication` in IntelliJ. From the repository root, the terminal alternatives are:

```powershell
cd backend/backend
.\mvnw.cmd spring-boot:run
```

```bash
cd backend/backend
sh ./mvnw spring-boot:run
```

Spring Boot listens on `http://localhost:8080`. Open [the health endpoint](http://localhost:8080/api/health) to check that the API is responding. Restart the backend after changing its environment variables.

### 4. Start the frontend

From the repository root in a separate terminal:

```bash
cd frontend
npm ci
npm run dev
```

Open [http://localhost:5173](http://localhost:5173) and sign in as `manager` with the password you configured. The current frontend API URL and the backend's allowed frontend origin use these localhost ports.

## Run the backend tests

From `backend/backend`, run `.\mvnw.cmd test` on Windows PowerShell or `sh ./mvnw test` on macOS and Linux. The suite covers 11 cases. It simulates Gemini responses and uses H2 for the database-backed test, so it can run without a live Gemini key or a running MySQL server.

## Repository layout

| Path | Contents |
| --- | --- |
| [`frontend/src/`](frontend/src/) | React screens, Kanban board, task details, draft editor, and progress reporting |
| [`backend/backend/src/main/java/`](backend/backend/src/main/java/) | Spring controllers, Gemini integration, roster, JPA entities, and repositories |
| [`backend/backend/src/main/resources/`](backend/backend/src/main/resources/) | Backend and database connection settings |
| [`backend/backend/src/test/`](backend/backend/src/test/) | JUnit tests and test configuration |
| [`backend/db-migrations/`](backend/db-migrations/) | SQL for updating an existing schema |
