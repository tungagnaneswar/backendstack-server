package com.example.backendstack.repository;

import com.example.backendstack.entity.PinnedResource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PinnedResourceRepository extends JpaRepository<PinnedResource, PinnedResource.Id> {

    List<PinnedResource> findByIdUserIdOrderByCreatedAtAsc(Integer userId);

    void deleteByIdUserIdAndIdResourceId(Integer userId, String resourceId);
}
