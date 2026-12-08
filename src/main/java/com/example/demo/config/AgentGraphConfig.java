package com.example.demo.config;

import com.example.demo.tools.CommerceTools;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.checkpoint.BaseCheckpointSaver;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.spring.ai.agent.SkilledReactSubAgent;
import org.bsc.langgraph4j.spring.ai.agentexecutor.AgentExecutorEx;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

import java.nio.charset.StandardCharsets;

@Configuration
public class AgentGraphConfig {

    @Bean
    public BaseCheckpointSaver checkpointSaver() {
        return new MemorySaver();
    }

    @Bean
    public CompiledGraph<AgentExecutorEx.State> supervisorGraph(
            ChatModel chatModel,
            CommerceTools commerceTools,
            BaseCheckpointSaver saver,
            @Value("classpath:skills/marketplace/SKILL.md") Resource marketplaceSkill,
            @Value("classpath:skills/payment/SKILL.md") Resource paymentSkill
    ) throws Exception {

        var marketplaceSubAgent = SkilledReactSubAgent.builder()
                .chatModel(chatModel)
                .toolsFromObject(commerceTools)
                .build(() -> marketplaceSkill.getContentAsString(StandardCharsets.UTF_8), null);

        var paymentCompileConfig = CompileConfig.builder()
                .checkpointSaver(saver)
                .interruptBefore("chargeCard")
                .releaseThread(false)
                .build();

        var paymentSubAgent = SkilledReactSubAgent.builder()
                .chatModel(chatModel)
                .toolsFromObject(commerceTools)
                .build(() -> paymentSkill.getContentAsString(StandardCharsets.UTF_8), paymentCompileConfig);

        return AgentExecutorEx.builder()
                .chatModel(chatModel)
                .defaultSystem("You are a coordinator. Delegate catalog lookups and payments to your specialist sub-agents.")
                .tool(marketplaceSubAgent)
                .tool(paymentSubAgent)
                .build()
                .compile(CompileConfig.builder()
                        .checkpointSaver(saver)
                        .releaseThread(false)
                        .build());
    }
}