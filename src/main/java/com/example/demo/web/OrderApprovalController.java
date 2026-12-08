package com.example.demo.web;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphDefinition;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.spring.ai.agentexecutor.AgentExecutorEx;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/orders")
public class OrderApprovalController {

    private final CompiledGraph<AgentExecutorEx.State> graph;
    private final ExecutorService executor = Executors.newCachedThreadPool();

    public OrderApprovalController(CompiledGraph<AgentExecutorEx.State> graph) {
        this.graph = graph;
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter startOrderStream(@RequestBody Map<String, String> body) {
        // Reuse existing threadId for multi-turn follow-ups ("Yes"), or create a new one
        String threadId = (body.get("threadId") != null && !body.get("threadId").isBlank())
                ? body.get("threadId")
                : UUID.randomUUID().toString();

        var config = RunnableConfig.builder().threadId(threadId).build();
        var input = Map.<String, Object>of("messages", new UserMessage(body.get("prompt")));

        return streamGraphExecution(threadId, input, config);
    }

    @PostMapping(value = "/{threadId}/approve/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter approveOrderStream(@PathVariable String threadId) {
        var config = RunnableConfig.builder().threadId(threadId).build();

        // Passing null resumes from the saved checkpoint into chargeCard
        return streamGraphExecution(threadId, null, config);
    }

    @PostMapping("/{threadId}/reject")
    public Map<String, Object> rejectOrder(@PathVariable String threadId,
                                           @RequestBody(required = false) Map<String, String> body) throws Exception {
        var config = RunnableConfig.builder().threadId(threadId).build();
        String reason = (body != null && body.containsKey("reason"))
                ? body.get("reason")
                : "Declined by operator.";

        graph.updateState(
                config,
                Map.of("messages", new AssistantMessage("Payment rejected: " + reason)),
                GraphDefinition.END
        );

        return Map.of(
                "threadId", threadId,
                "status", "REJECTED",
                "message", reason
        );
    }

    private SseEmitter streamGraphExecution(String threadId,
                                            Map<String, Object> input,
                                            RunnableConfig config) {
        SseEmitter emitter = new SseEmitter(120_000L);

        executor.execute(() -> {
            String lastStepText = "";
            try {
                // 1. Send threadId immediately so the UI binds to the thread
                emitter.send(SseEmitter.event()
                        .name("session")
                        .data(Map.of("threadId", threadId)));

                // 2. Stream each LangGraph4j node transition as it completes
                for (NodeOutput<AgentExecutorEx.State> step : graph.stream(input, config)) {
                    String nodeName = step.node();
                    String preview = step.state().lastMessage()
                            .map(msg -> msg.getText() != null ? msg.getText() : msg.toString())
                            .orElse("");

                    if (!preview.isBlank()) {
                        lastStepText = preview;
                    }

                    emitter.send(SseEmitter.event()
                            .name("node")
                            .data(Map.of(
                                    "threadId", threadId,
                                    "node", nodeName,
                                    "preview", preview
                            )));
                }

                // 3. Check checkpoint after stream halts (ignore "__END__")
                boolean paused = false;
                String nextNode = GraphDefinition.END;
                String finalAnswer = lastStepText;

                try {
                    var snapshot = graph.getState(config);
                    nextNode = snapshot.next() != null ? snapshot.next() : GraphDefinition.END;
                    paused = !nextNode.isEmpty() && !GraphDefinition.END.equals(nextNode);
                    finalAnswer = snapshot.state().lastMessage()
                            .map(msg -> msg.getText() != null ? msg.getText() : msg.toString())
                            .orElse(lastStepText);
                } catch (IllegalStateException ignored) {
                    // Fallback if graph exited cleanly without retaining a parent checkpoint
                }

                if (paused) {
                    emitter.send(SseEmitter.event()
                            .name("paused")
                            .data(Map.of(
                                    "threadId", threadId,
                                    "status", "AWAITING_APPROVAL",
                                    "nextNode", nextNode
                            )));
                } else {
                    emitter.send(SseEmitter.event()
                            .name("completed")
                            .data(Map.of(
                                    "threadId", threadId,
                                    "status", "COMPLETED",
                                    "nextNode", nextNode,
                                    "lastMessage", finalAnswer
                            )));
                }

                emitter.complete();
            } catch (Exception ex) {
                try {
                    emitter.send(SseEmitter.event()
                            .name("error")
                            .data(Map.of("message", ex.getMessage() != null ? ex.getMessage() : "Stream execution error")));
                } catch (IOException ignored) {
                }
                emitter.completeWithError(ex);
            }
        });

        return emitter;
    }
}