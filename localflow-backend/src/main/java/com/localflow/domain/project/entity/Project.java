package com.localflow.domain.project.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import com.localflow.domain.user.entity.UserAccount;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "projects")
public class Project {
    @Id
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private UserAccount owner;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(length = 255)
    private String rootDirectoryName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProjectStatus status;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Project() {
    }

    private Project(UserAccount owner, String name, String description) {
        this.id = UUID.randomUUID().toString();
        this.owner = owner;
        this.name = name;
        this.description = description;
        this.status = ProjectStatus.CREATED;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public static Project create(String name, String description) {
        return new Project(null, name, description);
    }

    public static Project create(UserAccount owner, String name, String description) {
        return new Project(owner, name, description);
    }

    public void update(String name, String description) {
        this.name = name;
        this.description = description;
        this.updatedAt = Instant.now();
    }

    public void attachDirectory(String rootDirectoryName) {
        this.rootDirectoryName = rootDirectoryName;
        this.status = ProjectStatus.READY;
        this.updatedAt = Instant.now();
    }

    public String getId() { return id; }
    public UserAccount getOwner() { return owner; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getRootDirectoryName() { return rootDirectoryName; }
    public ProjectStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
