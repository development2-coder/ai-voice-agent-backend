package com.infinitio.aivoiceplatform.flow.service.impl;

import com.infinitio.aivoiceplatform.flow.dto.response.FlowExecutionResult;
import com.infinitio.aivoiceplatform.flow.service.FlowExecutionReadService;
import com.infinitio.aivoiceplatform.flow.service.FlowExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FlowExecutionReadServiceImpl
        implements FlowExecutionReadService {

    private final FlowExecutionService flowExecutionService;

    @Override
    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            readOnly = true
    )
    public FlowExecutionResult getExecution(String executionPublicId) {
        return flowExecutionService.getExecution(executionPublicId);
    }
}