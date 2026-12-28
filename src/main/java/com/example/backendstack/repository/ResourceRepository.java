package com.example.backendstack.repository;

import com.example.backendstack.entity.Resource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ResourceRepository extends JpaRepository<Resource, String> {

    List<Resource> findByIsPublishedTrueAndDeletedAtIsNullOrderByPositionAscIdAsc();

    List<Resource> findByDeletedAtIsNullOrderByPositionAscIdAsc();
}
