package com.infinitio.aivoiceplatform.agent.controller;

import com.infinitio.aivoiceplatform.agent.constant.AgentMessages;
import com.infinitio.aivoiceplatform.agent.dto.request.CreateAgentRequest;
import com.infinitio.aivoiceplatform.agent.dto.request.UpdateAgentRequest;
import com.infinitio.aivoiceplatform.agent.dto.response.AgentResponse;
import com.infinitio.aivoiceplatform.agent.dto.response.AgentWorkspaceResponse;
import com.infinitio.aivoiceplatform.agent.service.AgentService;
import com.infinitio.aivoiceplatform.common.dto.ApiResponse;
import com.infinitio.aivoiceplatform.common.dto.PageResponse;
import com.infinitio.aivoiceplatform.common.util.ResponseBuilder;
import com.infi.library.annotation.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import com.infinitio.aivoiceplatform.agent.dto.request.CopyAgentRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * REST Controller for Agent Management.
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/agents")
@Tag(
        name = "Agent",
        description = "AI Voice Agent Management APIs"
)
public class AgentController {

    private final AgentService agentService;


    // =========================================================
    // CREATE
    // =========================================================

    @Operation(summary = "Create Agent")
    @RequiresPermission("AGENT_CREATE")
    @PostMapping
    public ResponseEntity<ApiResponse<AgentResponse>> create(
            @Valid @RequestBody CreateAgentRequest request) {

        log.info("REST Request : Create Agent");

        AgentResponse response =
                agentService.create(request);

        return ResponseBuilder.created(
                response,
                AgentMessages.AGENT_CREATED
        );
    }


    // =========================================================
    // UPDATE
    // =========================================================

    @Operation(summary = "Update Agent")
    @PutMapping
    @RequiresPermission("AGENT_UPDATE")
    public ResponseEntity<ApiResponse<AgentResponse>> update(
            @Valid @RequestBody UpdateAgentRequest request) {

        log.info(
                "REST Request : Update Agent | Public Id : {}",
                request.getPublicId()
        );

        AgentResponse response =
                agentService.update(request);

        return ResponseBuilder.success(
                response,
                AgentMessages.AGENT_UPDATED
        );
    }

    // =========================================================
// COPY
// =========================================================

    /**
     * Creates a complete copy of an existing Agent.
     *
     * @param publicId source Agent public identifier
     * @param request copy request
     * @return copied Agent
     */
    @Operation(summary = "Copy Agent")
    @PostMapping("/{publicId}/copy")
    @RequiresPermission("AGENT_CREATE")
    public ResponseEntity<ApiResponse<AgentResponse>> copy(
            @PathVariable String publicId,
            @Valid @RequestBody CopyAgentRequest request) {

        log.info(
                "REST Request : Copy Agent | Source Public Id : {}",
                publicId
        );

        AgentResponse response =
                agentService.copy(
                        publicId,
                        request
                );

        return ResponseBuilder.created(
                response,
                AgentMessages.AGENT_COPIED
        );
    }


    // =========================================================
    // GET BY PUBLIC ID
    // =========================================================

    @Operation(summary = "Get Agent By Public Id")
    @GetMapping("/{publicId}")
    @RequiresPermission("AGENT_VIEW")
    public ResponseEntity<ApiResponse<AgentResponse>> getByPublicId(
            @PathVariable String publicId) {

        log.info(
                "REST Request : Get Agent | Public Id : {}",
                publicId
        );

        AgentResponse response =
                agentService.getByPublicId(publicId);

        return ResponseBuilder.success(
                response,
                "Agent fetched successfully."
        );
    }


    // =========================================================
    // GET ALL
    // =========================================================

    @Operation(summary = "Get All Agents")
    @GetMapping
    @RequiresPermission("AGENT_VIEW")
    public ResponseEntity<ApiResponse<PageResponse<AgentResponse>>> getAll() {

        log.info("REST Request : Get All Agents");

        PageResponse<AgentResponse> response =
                agentService.getAll();

        return ResponseBuilder.success(
                response,
                "Agents fetched successfully."
        );
    }

    // =========================================================
// GET AGENTS BY TENANT
// =========================================================

    @Operation(summary = "Get Agents By Tenant Public ID")
    @GetMapping("/tenant/{tenantPublicId}")
    @RequiresPermission("AGENT_VIEW")
    public ResponseEntity<ApiResponse<PageResponse<AgentResponse>>>
    getByTenantPublicId(
            @PathVariable String tenantPublicId) {

        log.info(
                "REST Request: Get Agents By Tenant Public ID: {}",
                tenantPublicId
        );

        PageResponse<AgentResponse> response =
                agentService.getByTenantPublicId(tenantPublicId);

        return ResponseBuilder.success(
                response,
                "Tenant agents fetched successfully."
        );
    }


    // =========================================================
    // DELETE
    // =========================================================

    @Operation(summary = "Delete Agent")
    @DeleteMapping("/{publicId}")
    @RequiresPermission("AGENT_DELETE")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable String publicId) {

        log.info(
                "REST Request : Delete Agent | Public Id : {}",
                publicId
        );

        agentService.delete(publicId);

        return ResponseBuilder.success(
                null,
                AgentMessages.AGENT_DELETED
        );
    }


    // =========================================================
    // ACTIVATE
    // =========================================================

    @Operation(summary = "Activate Agent")
    @PatchMapping("/{publicId}/activate")
    @RequiresPermission("AGENT_UPDATE")
    public ResponseEntity<ApiResponse<Void>> activate(
            @PathVariable String publicId) {

        log.info(
                "REST Request : Activate Agent | Public Id : {}",
                publicId
        );

        agentService.activate(publicId);

        return ResponseBuilder.success(
                null,
                AgentMessages.AGENT_ACTIVATED
        );
    }


    // =========================================================
    // DEACTIVATE
    // =========================================================

    @Operation(summary = "Deactivate Agent")
    @PatchMapping("/{publicId}/deactivate")
    @RequiresPermission("AGENT_UPDATE")
    public ResponseEntity<ApiResponse<Void>> deactivate(
            @PathVariable String publicId) {

        log.info(
                "REST Request : Deactivate Agent | Public Id : {}",
                publicId
        );

        agentService.deactivate(publicId);

        return ResponseBuilder.success(
                null,
                AgentMessages.AGENT_DEACTIVATED
        );
    }

    /**
     * Gets the complete Agent workspace required by the
     * visual Flow Builder.
     *
     * @param publicId Agent public identifier
     * @return Agent workspace
     */
    @Operation(
            summary = "Get Agent Workspace"
    )
    @GetMapping("/{publicId}/workspace")
    @RequiresPermission("AGENT_VIEW")
    public ResponseEntity<ApiResponse<AgentWorkspaceResponse>>
    getWorkspace(
            @PathVariable String publicId) {

        log.info(
                "REST Request : Get Agent Workspace | Public Id : {}",
                publicId
        );

        AgentWorkspaceResponse response =
                agentService.getWorkspace(
                        publicId
                );

        return ResponseBuilder.success(
                response,
                "Agent workspace fetched successfully."
        );
    }
}