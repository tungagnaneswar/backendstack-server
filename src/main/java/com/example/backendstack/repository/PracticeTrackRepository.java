package com.example.backendstack.repository;

import com.example.backendstack.entity.PracticeTrack;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PracticeTrackRepository extends JpaRepository<PracticeTrack, String> {

    List<PracticeTrack> findAllByOrderByPositionAsc();
}
