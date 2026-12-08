package com.infinitio.aivoiceplatform.transcript.service;

import java.util.List;
import com.infinitio.aivoiceplatform.transcript.dto.response.CallTranscriptResponse;
import com.infinitio.aivoiceplatform.transcript.dto.request.CreateTranscriptRequest;
import com.infinitio.aivoiceplatform.transcript.dto.request.UpdateTranscriptRequest;
import com.infinitio.aivoiceplatform.transcript.dto.response.TranscriptResponse;

/**
 * Service contract for transcript operations.
 *
 * <p>
 * Transcript records are associated directly with a call.
 * </p>
 *
 * @author Infinitio Digital
 * @version 1.0.0
 */
public interface TranscriptService {

    /**
     * Creates a transcript segment for a call.
     *
     * @param request transcript creation request
     * @return created transcript
     */
    TranscriptResponse create(
            CreateTranscriptRequest request
    );

    /**
     * Retrieves a transcript by public identifier.
     *
     * @param publicId transcript public identifier
     * @return transcript response
     */
    TranscriptResponse getByPublicId(
            String publicId
    );

    /**
     * Retrieves all transcripts belonging to a call.
     *
     * @param callPublicId call public identifier
     * @return transcripts ordered by sequence number
     */
    List<TranscriptResponse> getByCallPublicId(
            String callPublicId
    );

    /**
     * Updates a transcript.
     *
     * @param publicId transcript public identifier
     * @param request update request
     * @return updated transcript
     */
    TranscriptResponse update(
            String publicId,
            UpdateTranscriptRequest request
    );

    /**
     * Soft deletes a transcript.
     *
     * @param publicId transcript public identifier
     */
    void delete(
            String publicId
    );

    /**
     * Activates a transcript.
     *
     * @param publicId transcript public identifier
     */
    void activate(
            String publicId
    );

    /**
     * Deactivates a transcript.
     *
     * @param publicId transcript public identifier
     */
    void deactivate(
            String publicId
    );


    /**
     * Finalizes the transcript for a completed call.
     *
     * <p>
     * Creates or updates one complete transcript record
     * containing the entire conversation from the call.
     * </p>
     *
     * @param callPublicId call public identifier
     * @param callRecordingPublicId call recording public identifier
     * @return finalized transcript
     */
    TranscriptResponse finalizeCallTranscript(
            String callPublicId,
            String callRecordingPublicId
    );

    /**
     * Retrieves the complete conversation transcript stored
     * in the compressed transcript artifact for a call.
     *
     * @param callPublicId call public identifier
     * @return complete call transcript
     */
    CallTranscriptResponse getCompleteCallTranscript(
            String callPublicId
    );

    /**
     * Checks whether a call already has valid conversation messages
     * in the runtime transcript artifact or legacy conversation storage.
     *
     * @param callPublicId call public identifier
     * @return true if at least one valid conversation message exists
     */
    boolean hasConversationMessages(String callPublicId);
}