package me.yavor.issuetracker.data.repositories.issue;

import me.yavor.issuetracker.data.entities.issue.AssignmentEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssignmentEventRepository extends JpaRepository<AssignmentEvent, Long> {
}
