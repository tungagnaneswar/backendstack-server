package com.example.backendstack.repository;

import com.example.backendstack.entity.PracticeDraft;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PracticeDraftRepository extends JpaRepository<PracticeDraft, PracticeDraft.Id> {

    Optional<PracticeDraft> findByIdUserIdAndIdProblemId(Integer userId, String problemId);
}
