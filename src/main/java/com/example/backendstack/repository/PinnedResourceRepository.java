package com.example.backendstack.repository;

import com.example.backendstack.entity.PinnedResource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface PinnedResourceRepository extends JpaRepository<PinnedResource, PinnedResource.Id> {

    List<PinnedResource> findByIdUserIdOrderByCreatedAtAsc(UUID userId);

    void deleteByIdUserIdAndIdResourceId(UUID userId, String resourceId);
}
