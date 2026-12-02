package com.localflow.domain.project.repository;

import com.localflow.domain.project.entity.Project;
import com.localflow.domain.user.entity.UserAccount;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ProjectRepository extends JpaRepository<Project, String> {
    List<Project> findAllByOwner_IdOrderByUpdatedAtDesc(String ownerId);
    boolean existsByIdAndOwner_Id(String projectId, String ownerId);

    @Modifying
    @Query("update Project p set p.owner = :owner where p.owner is null")
    int assignOwnerToUnowned(UserAccount owner);
}
