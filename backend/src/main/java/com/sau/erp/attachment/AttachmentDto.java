package com.sau.erp.attachment;

import java.time.Instant;

public record AttachmentDto(Long id, String fileName, String contentType, long sizeBytes, String sha256,
                            Instant createdAt) {

    public static AttachmentDto from(Attachment a) {
        return new AttachmentDto(a.getId(), a.getFileName(), a.getContentType(), a.getSizeBytes(), a.getSha256(),
                a.getCreatedAt());
    }
}
