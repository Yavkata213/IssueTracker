package me.yavor.issuetracker.data.entities.issue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

import java.util.UUID;

/** The bytes of an attachment (table attachment_data). Only AttachmentStore touches it. */
@Entity
@Table(name = "attachment_data")
@Getter
@Setter
@NoArgsConstructor
public class AttachmentData implements Persistable<UUID> {
    @Id
    @Column(name = "attachment_id")
    private UUID attachmentId;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(nullable = false, updatable = false)
    private byte[] content;

    @Override
    public UUID getId() {
        return attachmentId;
    }

    /** Rows are only ever inserted (the bytes never change), so Hibernate need not select first. */
    @Override
    public boolean isNew() {
        return true;
    }
}
