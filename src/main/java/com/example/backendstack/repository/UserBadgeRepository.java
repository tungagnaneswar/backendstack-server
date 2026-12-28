package com.example.backendstack.repository;

import com.example.backendstack.entity.UserBadge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface UserBadgeRepository extends JpaRepository<UserBadge, UserBadge.Id> {

    List<UserBadge> findByIdUserIdOrderByAwardedAtAsc(UUID userId);
}
