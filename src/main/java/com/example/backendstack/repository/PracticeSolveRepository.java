package com.example.backendstack.repository;

import com.example.backendstack.entity.PracticeSolve;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface PracticeSolveRepository extends JpaRepository<PracticeSolve, PracticeSolve.Id> {

    List<PracticeSolve> findByIdUserIdOrderBySolvedAtAsc(UUID userId);

    void deleteByIdUserIdAndIdProblemId(UUID userId, String problemId);
}
