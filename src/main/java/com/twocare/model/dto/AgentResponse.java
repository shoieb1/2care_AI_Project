package com.twocare.model.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Response DTO from AgentService containing the reply text,
 * tool execution traces, and LLM latency metrics.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentResponse {

    private String text;
    private List<ToolTrace> toolTraces;
    private long llmDurationMs;
    
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToolTrace {
        private String tool;
        private Map<String, Object> args;
        private long durationMs;
        private boolean success;
    }

   
}
