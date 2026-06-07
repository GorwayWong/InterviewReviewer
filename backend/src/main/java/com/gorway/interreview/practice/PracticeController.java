package com.gorway.interreview.practice;

import com.gorway.interreview.common.Result;
import com.gorway.interreview.practice.PracticeDtos.NextCardResponse;
import com.gorway.interreview.practice.PracticeDtos.QuestionDto;
import com.gorway.interreview.practice.PracticeDtos.ReviewRequest;
import com.gorway.interreview.practice.PracticeDtos.ReviewResponse;
import com.gorway.interreview.practice.PracticeDtos.UpdateAnswerRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/practice")
public class PracticeController {

    private final PracticeService practiceService;

    public PracticeController(PracticeService practiceService) {
        this.practiceService = practiceService;
    }

    @GetMapping("/next")
    public Result<NextCardResponse> next(
        @RequestParam(name = "topicIds", required = false) List<UUID> topicIds,
        @RequestParam(name = "includeNew", defaultValue = "true") boolean includeNew,
        @RequestParam(name = "offset", defaultValue = "0") int offset
    ) {
        return Result.ok(practiceService.next(topicIds, includeNew, offset));
    }

    @PostMapping("/review")
    public Result<ReviewResponse> review(@Valid @RequestBody ReviewRequest request) {
        return Result.ok(practiceService.review(request));
    }

    @PatchMapping("/questions/{questionId}/answer")
    public Result<QuestionDto> updateQuestionAnswer(
        @PathVariable UUID questionId,
        @Valid @RequestBody UpdateAnswerRequest request
    ) {
        return Result.ok(practiceService.updateQuestionAnswer(questionId, request));
    }

    @DeleteMapping("/questions/{questionId}")
    public Result<Void> deleteQuestion(@PathVariable UUID questionId) {
        practiceService.deleteQuestion(questionId);
        return Result.ok(null);
    }
}
