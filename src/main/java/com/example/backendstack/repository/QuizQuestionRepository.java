package com.example.backendstack.repository;

import com.example.backendstack.entity.QuizQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface QuizQuestionRepository extends JpaRepository<QuizQuestion, QuizQuestion.Id> {

    @Query("""
            SELECT q FROM QuizQuestion q
            JOIN Quiz quiz ON quiz.id = q.id.quizId
            LEFT JOIN Course c ON c.id = quiz.courseId
            WHERE quiz.id = :quizId
              AND quiz.isPublished = true
              AND (quiz.courseId IS NULL OR c.isPublished = true)
            ORDER BY q.id.position ASC
            """)
    List<QuizQuestion> findPublishedQuestionsByQuizId(@Param("quizId") UUID quizId);
}
