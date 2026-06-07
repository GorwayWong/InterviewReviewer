package com.gorway.interreview.practice;

import com.gorway.interreview.auth.SecurityUtils;
import com.gorway.interreview.common.ApiException;
import com.gorway.interreview.practice.PracticeDtos.NextCardResponse;
import com.gorway.interreview.practice.PracticeDtos.QuestionDto;
import com.gorway.interreview.practice.PracticeDtos.ReviewRequest;
import com.gorway.interreview.practice.PracticeDtos.ReviewResponse;
import com.gorway.interreview.practice.PracticeDtos.ReviewCardDto;
import com.gorway.interreview.practice.PracticeDtos.UpdateAnswerRequest;
import com.gorway.interreview.question.Question;
import com.gorway.interreview.question.QuestionEmbeddingRepository;
import com.gorway.interreview.question.QuestionRepository;
import com.gorway.interreview.question.QuestionTopicRepository;
import com.gorway.interreview.source.SourceQuestionRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PracticeService {

    private final ReviewCardRepository reviewCardRepository;
    private final ReviewLogRepository reviewLogRepository;
    private final QuestionRepository questionRepository;
    private final QuestionTopicRepository questionTopicRepository;
    private final QuestionEmbeddingRepository questionEmbeddingRepository;
    private final SourceQuestionRepository sourceQuestionRepository;
    private final ReviewScheduler reviewScheduler;

    public PracticeService(
        ReviewCardRepository reviewCardRepository,
        ReviewLogRepository reviewLogRepository,
        QuestionRepository questionRepository,
        QuestionTopicRepository questionTopicRepository,
        QuestionEmbeddingRepository questionEmbeddingRepository,
        SourceQuestionRepository sourceQuestionRepository,
        ReviewScheduler reviewScheduler
    ) {
        this.reviewCardRepository = reviewCardRepository;
        this.reviewLogRepository = reviewLogRepository;
        this.questionRepository = questionRepository;
        this.questionTopicRepository = questionTopicRepository;
        this.questionEmbeddingRepository = questionEmbeddingRepository;
        this.sourceQuestionRepository = sourceQuestionRepository;
        this.reviewScheduler = reviewScheduler;
    }

    @Transactional(readOnly = true)
    public NextCardResponse next(List<UUID> topicIds, boolean includeNew, int offset) {
        UUID userId = SecurityUtils.currentUserId();
        Instant now = Instant.now();
        boolean useTopics = topicIds != null && !topicIds.isEmpty();
        List<ReviewCard> candidates = useTopics
            ? reviewCardRepository.findPracticeCandidates(userId, topicIds, true)
            : reviewCardRepository.findByUserId(userId);
        List<ReviewCard> orderedCandidates = candidates.stream()
            .filter(card -> includeNew || card.getMemoryState() != MemoryState.NEW)
            .sorted(practiceComparator(now))
            .toList();
        if (orderedCandidates.isEmpty()) {
            return null;
        }
        int selectedIndex = Math.min(Math.max(offset, 0), orderedCandidates.size() - 1);
        return NextCardResponse.from(orderedCandidates.get(selectedIndex), selectedIndex + 1, orderedCandidates.size());
    }

    @Transactional
    public ReviewResponse review(ReviewRequest request) {
        UUID userId = SecurityUtils.currentUserId();
        ReviewCard card = reviewCardRepository.findByIdAndUserId(request.reviewCardId(), userId)
            .orElseThrow(() -> ApiException.notFound("Review card not found"));
        ReviewScheduler.ScheduleResult schedule = reviewScheduler.apply(card, request.memoryGrade(), Instant.now());
        ReviewLog log = new ReviewLog();
        log.setReviewCardId(card.getId());
        log.setGrade(request.memoryGrade());
        log.setResponseMs(request.responseMs());
        log.setSchedulerSnapshotJson("""
            {"dueAt":"%s","stability":%.2f,"difficulty":%.2f,"intervalSeconds":%d}
            """.formatted(schedule.dueAt(), schedule.stability(), schedule.difficulty(), schedule.interval().toSeconds()).trim());
        reviewLogRepository.save(log);
        return new ReviewResponse(card.getDueAt(), ReviewCardDto.from(card));
    }

    @Transactional
    public QuestionDto updateQuestionAnswer(UUID questionId, UpdateAnswerRequest request) {
        UUID userId = SecurityUtils.currentUserId();
        if (!reviewCardRepository.existsByUserIdAndQuestionId(userId, questionId)) {
            throw ApiException.notFound("Question not found");
        }
        Question question = questionRepository.findByIdAndUserId(questionId, userId)
            .orElseThrow(() -> ApiException.notFound("Question not found"));
        question.setAnswerMd(request.answerMd().trim());
        return QuestionDto.from(question);
    }

    @Transactional
    public void deleteQuestion(UUID questionId) {
        UUID userId = SecurityUtils.currentUserId();
        if (!reviewCardRepository.existsByUserIdAndQuestionId(userId, questionId)) {
            throw ApiException.notFound("Question not found");
        }

        List<UUID> reviewCardIds = reviewCardRepository.findIdsByUserIdAndQuestionId(userId, questionId);
        if (!reviewCardIds.isEmpty()) {
            reviewLogRepository.deleteByReviewCardIdIn(reviewCardIds);
        }
        reviewCardRepository.deleteByUserIdAndQuestion_Id(userId, questionId);
        sourceQuestionRepository.deleteByUserIdAndQuestionId(userId, questionId);

        if (reviewCardRepository.countByQuestion_Id(questionId) == 0 && sourceQuestionRepository.countByQuestionId(questionId) == 0) {
            deleteQuestionFully(questionId);
        }
    }

    private void deleteQuestionFully(UUID questionId) {
        sourceQuestionRepository.deleteByQuestionId(questionId);
        questionTopicRepository.deleteByQuestionId(questionId);
        questionEmbeddingRepository.deleteByQuestionId(questionId);
        questionRepository.deleteById(questionId);
    }

    private Comparator<ReviewCard> practiceComparator(Instant now) {
        return Comparator
            .comparing((ReviewCard card) -> card.getDueAt().isAfter(now))
            .thenComparing(ReviewCard::getDueAt)
            .thenComparingInt(card -> switch (card.getMemoryState()) {
                case FORGOT -> 0;
                case VAGUE -> 1;
                case NEW -> 2;
                case REMEMBERED -> 3;
            })
            .thenComparing(ReviewCard::getId);
    }
}
