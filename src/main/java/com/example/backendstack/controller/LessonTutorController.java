package com.example.backendstack.controller;

import com.example.backendstack.dto.ApiResponse;
import com.example.backendstack.security.UserPrincipal;
import com.example.backendstack.service.LessonTutorService;
import com.example.backendstack.service.LessonTutorService.Answer;
import com.example.backendstack.service.LessonTutorService.Question;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class LessonTutorController {
    private final LessonTutorService tutor;

    @PostMapping("/api/learning/tutor")
    public ApiResponse.SuccessPayload<Answer> ask(@AuthenticationPrincipal UserPrincipal user,
                                                 @RequestBody Question question) {
        return ApiResponse.ok(tutor.ask(user.id(), question));
    }
}
