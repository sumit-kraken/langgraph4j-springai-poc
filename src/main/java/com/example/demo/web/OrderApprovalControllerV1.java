package com.example.demo.web;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphDefinition;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.spring.ai.agentexecutor.AgentExecutorEx;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

//@RestController
//@RequestMapping("/api/orders")
public class OrderApprovalControllerV1 {

    private final CompiledGraph<AgentExecutorEx.State> graph;

    public OrderApprovalControllerV1(CompiledGraph<AgentExecutorEx.State> graph) {
        this.graph = graph;
    }

    @PostMapping
    public Map<String, Object> createOrder(@RequestBody Map<String, String> body) {
        // Reuse existing threadId if sent by the UI; otherwise create a new one
        String threadId = (body.get("threadId") != null && !body.get("threadId").isBlank())
                ? body.get("threadId")
                : UUID.randomUUID().toString();
        var config = RunnableConfig.builder().threadId(threadId).build();

        var resultOpt = graph.invoke(
                Map.of("messages", new UserMessage(body.get("prompt"))),
                config
        );
        return inspectState(threadId, config, resultOpt.orElse(null));
    }

    @PostMapping("/{threadId}/approve")
    public Map<String, Object> approve(@PathVariable String threadId) {
        var config = RunnableConfig.builder().threadId(threadId).build();

        // Passing null resumes from the saved checkpoint into chargeCard
        var resultOpt =  graph.invoke((Map<String, Object>) null, config);
        return inspectState(threadId, config, resultOpt.orElse(null));
    }

    private Map<String, Object> inspectState(String threadId,
                                             RunnableConfig config,
                                             AgentExecutorEx.State fallbackState) {
        try {
            var snapshot = graph.getState(config);
            String nextNode = snapshot.next();

            // Only paused if nextNode exists AND is NOT "__END__"
            boolean paused = nextNode != null
                    && !nextNode.isEmpty()
                    && !GraphDefinition.END.equals(nextNode);

            String cleanText = snapshot.state().lastMessage()
                    .map(msg -> msg.getText() != null ? msg.getText() : msg.toString())
                    .orElse("");

            return Map.of(
                    "threadId", threadId,
                    "status", paused ? "AWAITING_APPROVAL" : "COMPLETED",
                    "nextNode", nextNode != null ? nextNode : GraphDefinition.END,
                    "lastMessage", cleanText
            );
        } catch (IllegalStateException e) {
            String msg = (fallbackState != null)
                    ? fallbackState.lastMessage().map(m -> m.getText() != null ? m.getText() : m.toString()).orElse("Completed")
                    : "Completed";
            return Map.of(
                    "threadId", threadId,
                    "status", "COMPLETED",
                    "nextNode", GraphDefinition.END,
                    "lastMessage", msg
            );
        }
    }

}