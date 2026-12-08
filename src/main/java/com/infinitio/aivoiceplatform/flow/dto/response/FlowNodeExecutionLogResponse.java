package com.infinitio.aivoiceplatform.flow.dto.response;

import lombok.*;

import java.time.LocalDateTime;
import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FlowNodeExecutionLogResponse {

    private String publicId;

    private String nodeKey;

    private String nodeType;

    private String nodeName;

    private Integer executionOrder;

    private String status;

    private Map<String, Object> inputData;

    private Map<String, Object> outputData;

    private String outputText;

    private String errorMessage;

    private LocalDateTime startedAt;

    private LocalDateTime completedAt;
}