# Skill-Based LangGraph4j HITL Commerce Demo

This project demonstrates a Spring Boot application that uses LangGraph4j and Spring AI to coordinate a parent ReAct agent with two specialist sub-agents:

- **Marketplace specialist**: searches the catalog and checks inventory.
- **Payment specialist**: charges the customer's payment method.

The payment specialist is protected with a LangGraph4j human-in-the-loop (HITL) checkpoint. When the graph is about to call `chargeCard`, execution pauses and waits for an operator to approve or reject the payment. The browser UI consumes server-sent events (SSE) to display graph node transitions and the approval state in real time.

The application uses a local Ollama model by default and serves a self-contained console at `http://localhost:8080`.

## Table of Contents

- [Features](#features)
- [Architecture](#architecture)
- [Technology Stack](#technology-stack)
- [Prerequisites](#prerequisites)
- [Quick Start](#quick-start)
- [Running the Application](#running-the-application)
- [Using the Web Console](#using-the-web-console)
- [API Reference](#api-reference)
- [How the HITL Flow Works](#how-the-hitl-flow-works)
- [Project Structure](#project-structure)
- [Configuration](#configuration)
- [Development and Testing](#development-and-testing)
- [Building and Running the JAR](#building-and-running-the-jar)
- [Example Requests](#example-requests)
- [Troubleshooting](#troubleshooting)
- [Known Demo Behavior](#known-demo-behavior)

## Features

- Parent coordinator built with LangGraph4j `AgentExecutorEx`
- Two skill-loaded sub-agents:
  - Marketplace catalog and stock lookup
  - Payment processing
- Human approval interrupt before `chargeCard`
- Approval resume and rejection paths
- Conversation checkpoints keyed by a `threadId`
- In-memory checkpoint storage
- Live SSE streaming of graph transitions
- Animated browser console showing agent and sub-agent activity
- REST API for starting, approving, and rejecting orders
- Local Ollama model integration through Spring AI
- Mock commerce tools that require no external payment provider

## Architecture

### High-Level Component Diagram

```mermaid
flowchart LR
    U[User / Operator] -->|Prompt| B[Browser Console<br/>index.html]
    B -->|POST /api/orders/stream| C[Spring Boot Controller]
    C -->|UserMessage + threadId| P[Parent Agent<br/>AgentExecutorEx]

    P -->|Marketplace request| M[Marketplace Sub-Agent<br/>SkilledReactSubAgent]
    P -->|Payment request| PAY[Payment Sub-Agent<br/>SkilledReactSubAgent]

    M --> CT[CommerceTools]
    PAY --> CT

    CT --> CAT[searchCatalog]
    CT --> STOCK[checkStock]
    CT --> CARD[chargeCard]

    P <-->|State and checkpoints| SAVER[MemorySaver<br/>BaseCheckpointSaver]
    PAY <-->|Interrupt before chargeCard| SAVER

    C -->|SSE session / node / paused / completed / error| B
    B -->|Approve thread| C
    B -->|Reject thread| C
```

### Agent Graph

```mermaid
flowchart TD
    START((Start)) --> COORD[Parent Coordinator]
    COORD -->|Catalog or inventory question| MARKET[Marketplace Specialist]
    COORD -->|Purchase or payment request| PAYMENT[Payment Specialist]

    MARKET --> LOOKUP[searchCatalog / checkStock]
    LOOKUP --> RESULT[Marketplace result]
    RESULT --> COORD

    PAYMENT --> READY{Product and amount known?}
    READY -->|Yes| INTERRUPT{{HITL checkpoint<br/>before chargeCard}}
    READY -->|No| ASK[Ask coordinator for missing information]
    ASK --> COORD

    INTERRUPT -->|Approve| CHARGE[chargeCard]
    INTERRUPT -->|Reject| REJECT[Record rejection]
    CHARGE --> TX[Payment confirmation]
    TX --> COORD
    REJECT --> COORD
    COORD --> END((Complete))
```

### Runtime Sequence

```mermaid
sequenceDiagram
    actor User
    participant UI as Browser Console
    participant API as Order Approval Controller
    participant Graph as LangGraph4j Supervisor
    participant Market as Marketplace Sub-Agent
    participant Pay as Payment Sub-Agent
    participant Saver as MemorySaver

    User->>UI: Enter purchase prompt
    UI->>API: POST /api/orders/stream
    API->>Graph: stream(messages, threadId)
    Graph->>Saver: Load or create thread state

    alt Catalog request
        Graph->>Market: Delegate catalog lookup
        Market->>Graph: Product price and stock
        Graph->>API: Node transition events
    else Purchase request
        Graph->>Pay: Delegate payment
        Pay->>Saver: Checkpoint before chargeCard
        Saver-->>API: Interrupt state / next node
        API-->>UI: SSE paused event
        UI-->>User: Show approval controls

        alt Operator approves
            User->>UI: Approve
            UI->>API: POST /{threadId}/approve/stream
            API->>Graph: Resume with null input
            Graph->>Pay: Continue chargeCard
            Pay-->>API: Transaction confirmation
        else Operator rejects
            User->>UI: Reject
            UI->>API: POST /{threadId}/reject
            API->>Saver: Record rejected state
            API-->>UI: Rejected response
        end
    end

    API-->>UI: SSE completed event
    UI-->>User: Final result
```

### SSE Event Flow

```mermaid
flowchart LR
    SESSION[session] --> NODE[node]
    NODE --> PAUSED[paused]
    NODE --> COMPLETED[completed]
    NODE --> ERROR[error]
    PAUSED --> APPROVE[approve/stream]
    PAUSED --> REJECT[/reject]
    APPROVE --> COMPLETED
    REJECT --> COMPLETED
```

## Technology Stack

| Component | Purpose |
|---|---|
| Java 17 | Application runtime |
| Spring Boot 4.2.0 | Web application framework |
| Spring Web MVC | REST and SSE endpoints |
| Spring AI 2.1.0 | Ollama chat-model integration and tool support |
| LangGraph4j 1.9.12 | Agent graph, sub-agents, checkpoints, and state |
| Ollama | Local LLM runtime |
| `llama3.2:latest` | Default configured chat model |
| Maven Wrapper | Dependency management and build commands |
| HTML, JavaScript, Tailwind CDN | Live browser console |
| JUnit 5 | Spring context test |

## Primitives Used

| Primitive | Usage |
|---|---|
| `AgentExecutorEx` | Reusable parent ReAct agent |
| `SkilledReactSubAgent` | Marketplace and payment skill sub-agents |
| `MemorySaver` | Stores graph state in process memory |
| `RunnableConfig.threadId` | Identifies an approval conversation |
| `interruptBefore("chargeCard")` | Stops before the payment tool executes |
| `SseEmitter` | Streams graph events to the browser |
| `@Tool` | Exposes commerce operations to the LLM |

## Prerequisites

### Required

- Windows, macOS, or Linux
- Java 17 or newer
- Maven is not required globally because the Maven Wrapper is included
- Ollama running on the host
- Internet access for:
  - Initial Maven dependency download
  - Loading Tailwind CSS in the browser through `cdn.tailwindcss.com`

### Optional

- An IDE such as IntelliJ IDEA or VS Code
- `curl` or PowerShell for direct API testing

## Quick Start

### 1. Install Ollama

Install Ollama from <https://ollama.com/download>, then confirm it is installed:

```powershell
ollama --version
```

### 2. Start Ollama

On Windows, Ollama normally starts as a background service. If it is not running, start it with:

```powershell
ollama serve
```

Keep this terminal open if Ollama was not already running as a service.

### 3. Download the Configured Model

The default application model is `llama3.2:latest`:

```powershell
ollama pull llama3.2:latest
```

Verify Ollama is reachable:

```powershell
curl http://localhost:11434/api/tags
```

### 4. Run the Spring Boot Application

From the repository root:

```powershell
.\mvnw.cmd spring-boot:run
```

Wait until the console reports that Spring has started on port `8080`.

### 5. Open the Console

Visit:

```text
http://localhost:8080
```

## Running the Application

### Windows

```powershell
.\mvnw.cmd clean spring-boot:run
```

### macOS or Linux

The repository also includes the Unix Maven Wrapper:

```bash
./mvnw spring-boot:run
```

If Maven reports that `mvnw` is not executable:

```bash
chmod +x mvnw
./mvnw spring-boot:run
```

### Verify Startup

Check the application endpoint:

```powershell
curl http://localhost:8080
```

The response should be the HTML application page.

### Stop the Application

Press `Ctrl+C` in the terminal running Spring Boot.

## Using the Web Console

1. Open `http://localhost:8080`.
2. Enter a prompt or select a preset.
3. Click **Stream Agent Graph**.
4. Watch the parent coordinator, marketplace specialist, and payment specialist transition in the interface.
5. If the payment specialist reaches the approval checkpoint:
   - Click **Approve & Stream Resume** to execute `chargeCard`.
   - Click **Reject Payment** to record a rejection.
6. Use **New Thread** to clear the browser thread and start a fresh conversation.

### Recommended Catalog Prompt

This prompt normally performs a read-only marketplace lookup and should not trigger payment approval:

```text
Is the Mechanical Keyboard currently in stock and what is the price?
```

### Recommended HITL Prompt

This prompt asks for a catalog lookup and a purchase:

```text
Check stock for a Mechanical Keyboard and buy 1 unit
```

The agent may pause before `chargeCard` and display **AWAITING_APPROVAL**.

### Follow-Up Prompt

For a conversation where the agent is asking for confirmation, the console exposes:

```text
Yes, proceed with the payment now
```

The browser reuses the existing `threadId` for follow-up messages.

## API Reference

Base URL:

```text
http://localhost:8080
```

All order endpoints require JSON unless otherwise noted.

### Start or Continue an Order Stream

```http
POST /api/orders/stream
Content-Type: application/json
Accept: text/event-stream
```

Request body:

```json
{
  "prompt": "Check stock for a Mechanical Keyboard and buy 1 unit",
  "threadId": "optional-existing-thread-id"
}
```

Behavior:

- If `threadId` is omitted or blank, the server generates a UUID.
- If `threadId` is supplied, the server resumes or continues that conversation.
- The response is an SSE stream.

### Resume an Approved Payment

```http
POST /api/orders/{threadId}/approve/stream
Accept: text/event-stream
```

Example:

```text
POST /api/orders/3d1eaf93-3db3-4cb7-a5b3-a10a5b8e6e9e/approve/stream
```

The server invokes the checkpointed graph with `null` input, allowing execution to continue at the point where it paused.

### Reject a Payment

```http
POST /api/orders/{threadId}/reject
Content-Type: application/json
```

Request body is optional:

```json
{
  "reason": "Declined by operator."
}
```

Example response:

```json
{
  "threadId": "3d1eaf93-3db3-4cb7-a5b3-a10a5b8e6e9e",
  "status": "REJECTED",
  "message": "Declined by operator."
}
```

## SSE Event Contract

The stream can emit these named events:

| Event | Meaning | Primary payload |
|---|---|---|
| `session` | Execution session established | `threadId` |
| `node` | One graph node has completed | `threadId`, `node`, `preview` |
| `paused` | Graph interrupted before a sensitive action | `threadId`, `status`, `nextNode` |
| `completed` | Graph reached completion | `threadId`, `status`, `nextNode`, `lastMessage` |
| `error` | Graph or stream execution failed | `message` |

Example:

```text
event: session
data: {"threadId":"3d1eaf93-3db3-4cb7-a5b3-a10a5b8e6e9e"}

event: paused
data: {"threadId":"3d1eaf93-3db3-4cb7-a5b3-a10a5b8e6e9e","status":"AWAITING_APPROVAL","nextNode":"chargeCard"}

event: completed
data: {"threadId":"3d1eaf93-3db3-4cb7-a5b3-a10a5b8e6e9e","status":"COMPLETED","nextNode":"__END__","lastMessage":"PAYMENT_SUCCESS: tx_88421"}
```

## How the HITL Flow Works

The graph configuration creates a payment sub-agent with a compile configuration containing:

```java
CompileConfig.builder()
    .checkpointSaver(saver)
    .interruptBefore("chargeCard")
    .releaseThread(false)
    .build();
```

`interruptBefore("chargeCard")` means:

1. The payment sub-agent can determine the product and amount.
2. The graph reaches the node immediately before `chargeCard`.
3. LangGraph4j saves the conversation checkpoint.
4. Execution stops instead of invoking the payment tool.
5. The REST controller inspects graph state and emits `paused`.
6. Approval resumes from the saved checkpoint.
7. Rejecting adds a rejection message to state and ends or redirects the flow.

`releaseThread(false)` keeps the thread available for approval or follow-up operations.

## Commerce Tools

The demo tools are deterministic mocks and do not call external systems.

### `searchCatalog(query)`

Returns a keyboard product:

```text
Product[id=SKU-901, name='Mechanical Keyboard', price=120.00]
```

### `checkStock(productId)`

Returns inventory for the demo product:

```text
SKU-901: 14 units in stock
```

### `chargeCard(productId, amount)`

Returns a mock successful transaction:

```text
PAYMENT_SUCCESS: tx_88421 for SKU-901 ($120.0)
```

This demo does **not** process a real charge.

## Project Structure

```text
demo1/
|-- pom.xml
|-- mvnw
|-- mvnw.cmd
|-- README.MD
|-- src/
|   |-- main/
|   |   |-- java/com/example/demo/
|   |   |   |-- SkillPocApplication.java
|   |   |   |-- config/
|   |   |   |   `-- AgentGraphConfig.java
|   |   |   |-- tools/
|   |   |   |   `-- CommerceTools.java
|   |   |   `-- web/
|   |   |       |-- OrderApprovalController.java
|   |   |       `-- OrderApprovalControllerV1.java
|   |   `-- resources/
|   |       |-- application.yml
|   |       |-- static/
|   |       |   `-- index.html
|   |       `-- skills/
|   |           |-- marketplace/
|   |           |   `-- SKILL.md
|   |           `-- payment/
|   |               `-- SKILL.md
|   `-- test/
|       `-- java/com/example/demo/
|           `-- SkillPocApplicationTests.java
`-- target/
```

### Important Source Files

| File | Responsibility |
|---|---|
| `SkillPocApplication.java` | Spring Boot entry point |
| `AgentGraphConfig.java` | Builds supervisor and sub-agent graphs |
| `CommerceTools.java` | Defines catalog, stock, and payment tools |
| `OrderApprovalController.java` | Implements live SSE endpoints |
| `OrderApprovalControllerV1.java` | Legacy synchronous controller variant, currently disabled |
| `application.yml` | Ollama, model, server, and logging settings |
| `SKILL.md` | Prompt metadata and allowed tools for a specialist |
| `index.html` | Interactive console and SSE client |

## Configuration

The active configuration is in `src/main/resources/application.yml`.

```yaml
spring:
  application:
    name: skill-hitl-poc
  ai:
    ollama:
      base-url: http://localhost:11434
      chat:
        options:
          model: llama3.2:latest
          temperature: 0.0
          num-ctx: 8192

server:
  port: 8080

logging:
  level:
    org.bsc.langgraph4j: DEBUG
    org.springframework.ai.chat.client: DEBUG
```

### Changing the Ollama Model

Pull another model:

```powershell
ollama pull mistral
```

Then update `application.yml`:

```yaml
model: mistral
```

Restart the Spring Boot application.

### Changing the Ollama URL

For a remote Ollama instance:

```yaml
spring:
  ai:
    ollama:
      base-url: http://remote-host:11434
```

### Changing the Server Port

```yaml
server:
  port: 8081
```

Then open `http://localhost:8081`.

### Using Environment Variables

Spring relaxed binding also permits environment overrides. For example:

```powershell
$env:SERVER_PORT="8081"
.\mvnw.cmd spring-boot:run
```

## Development and Testing

### Compile the Project

```powershell
.\mvnw.cmd compile
```

### Run Tests

```powershell
.\mvnw.cmd test
```

The included test loads the complete Spring application context:

```text
SkillPocApplicationTests.contextLoads
```

To skip tests during a build:

```powershell
.\mvnw.cmd package -DskipTests
```

## Building and Running the JAR

Build the executable JAR:

```powershell
.\mvnw.cmd clean package
```

The JAR is created in:

```text
target/demo1-0.0.1-SNAPSHOT.jar
```

Run it:

```powershell
java -jar target\demo1-0.0.1-SNAPSHOT.jar
```

The JAR still expects Ollama at `http://localhost:11434` unless the configuration is overridden.

## Example Requests

### Start a Catalog Request with PowerShell

PowerShell's `Invoke-RestMethod` is unsuitable for consuming a live SSE stream. Use `curl.exe` so that the actual curl executable, rather than a PowerShell alias, is invoked:

```powershell
curl.exe -N `
  -H "Accept: text/event-stream" `
  -H "Content-Type: application/json" `
  -d '{\"prompt\":\"Is the Mechanical Keyboard in stock and what is the price?\"}' `
  http://localhost:8080/api/orders/stream
```

The initial SSE response includes a `threadId`.

### Start a Purchase Request

```powershell
curl.exe -N `
  -H "Accept: text/event-stream" `
  -H "Content-Type: application/json" `
  -d '{\"prompt\":\"Check stock for a Mechanical Keyboard and buy 1 unit\"}' `
  http://localhost:8080/api/orders/stream
```

Keep the `threadId` from the returned `session` event.

### Approve a Paused Payment

```powershell
$threadId = "replace-with-thread-id"
curl.exe -N `
  -H "Accept: text/event-stream" `
  "http://localhost:8080/api/orders/$threadId/approve/stream"
```

### Reject a Paused Payment

```powershell
$threadId = "replace-with-thread-id"
curl.exe `
  -H "Content-Type: application/json" `
  -d '{\"reason\":\"Not authorized\"}' `
  "http://localhost:8080/api/orders/$threadId/reject"
```

## Troubleshooting

### Ollama is not reachable

Symptoms:

- Spring starts, but agent requests fail
- Connection refused from `localhost:11434`
- The model endpoint times out

Check:

```powershell
curl http://localhost:11434/api/tags
```

Then ensure Ollama is running:

```powershell
ollama serve
```

### Model is missing

Download the configured model:

```powershell
ollama pull llama3.2:latest
```

Confirm it exists:

```powershell
ollama list
```

### Port 8080 is already in use

Change the application port in `application.yml` or run:

```powershell
$env:SERVER_PORT="8081"
.\mvnw.cmd spring-boot:run
```

### The browser cannot load Tailwind styles

The HTML loads Tailwind from `cdn.tailwindcss.com`. Without internet access or with a blocked CDN, the console still loads, but styling may be unavailable.

### Maven dependency download fails

Retry after checking internet and proxy settings:

```powershell
.\mvnw.cmd clean compile
```

For a corporate proxy, configure Maven in `%USERPROFILE%\.m2\settings.xml`.

### No approval banner appears

Try the explicit purchase preset:

```text
Check stock for a Mechanical Keyboard and buy 1 unit
```

Also check:

- Ollama is running
- The model is available
- LangGraph4j debug logs show the graph reaching `chargeCard`
- Browser developer tools show no SSE or HTTP errors

### State is lost after restarting Spring Boot

This is expected. `MemorySaver` is process-local and volatile. Checkpoints are lost when the JVM restarts. Production deployments should replace it with a persistent checkpoint saver.

### A stream times out

The server configures each `SseEmitter` with a 120-second timeout. Long-running model calls or slow Ollama responses may exceed this limit.

## Known Demo Behavior

- Catalog and stock data are hard-coded mock responses.
- `chargeCard` is a mock tool and never charges a real payment method.
- Checkpoints are held in memory and disappear on application restart.
- The parent agent determines when to delegate work.
- Tool behavior depends partly on model interpretation and prompt adherence.
- The UI loads Tailwind from a CDN and therefore has an external browser dependency.
- `OrderApprovalControllerV1` is a legacy synchronous variant and is currently commented out.
- A purchase prompt does not guarantee that the model will invoke the payment sub-agent; model configuration and prompt wording influence routing.

## Security and Production Considerations

This repository is a proof of concept. Before production use:

- Replace mock tools with authenticated commerce and payment services.
- Add authorization to approval and rejection endpoints.
- Prevent arbitrary or unauthenticated checkpoint resumption.
- Replace `MemorySaver` with durable, distributed checkpoint storage.
- Avoid storing sensitive payment identifiers in prompts or logs.
- Use an approved payment provider and PCI-compliant flow.
- Add request validation and bounded prompt sizes.
- Configure HTTPS and production CORS policies.
- Set a timeout and retry policy for model and tool calls.
- Add audit logs for approvals and payment actions.
- Replace CDN-loaded frontend assets if offline or self-contained hosting is required.
