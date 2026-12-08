package me.yavor.issuetracker.data.entities.workspace;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/** The uploaded logo of a workspace (table workspace_logos); at most one per workspace. */
@Entity
@Table(name = "workspace_logos")
@Getter
@Setter
@NoArgsConstructor
public class WorkspaceLogo {
    @Id
    @Column(name = "workspace_id")
    private UUID workspaceId;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(nullable = false)
    private byte[] content;
}
