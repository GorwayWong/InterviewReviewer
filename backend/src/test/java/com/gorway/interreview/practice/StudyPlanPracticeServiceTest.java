package com.gorway.interreview.practice;

import static org.assertj.core.api.Assertions.assertThat;

import com.gorway.interreview.auth.AuthPrincipal;
import com.gorway.interreview.practice.PracticeDtos.CreatePlanRequest;
import com.gorway.interreview.practice.PracticeDtos.ReviewPlanItemRequest;
import com.gorway.interreview.practice.PracticeDtos.StudySessionResponse;
import com.gorway.interreview.question.Question;
import com.gorway.interreview.question.QuestionRepository;
import com.gorway.interreview.question.QuestionTopic;
import com.gorway.interreview.question.QuestionTopicRepository;
import com.gorway.interreview.topic.Topic;
import com.gorway.interreview.topic.TopicRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

@DataJpaTest(properties = {
    "spring.flyway.enabled=false",
    "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
class StudyPlanPracticeServiceTest {

    @Autowired
    private StudyPlanRepository studyPlanRepository;

    @Autowired
    private StudyPlanDayRepository studyPlanDayRepository;

    @Autowired
    private StudyPlanItemRepository studyPlanItemRepository;

    @Autowired
    private ReviewCardRepository reviewCardRepository;

    @Autowired
    private ReviewLogRepository reviewLogRepository;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private QuestionTopicRepository questionTopicRepository;

    @Autowired
    private TopicRepository topicRepository;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createsDailyQueueWithDueCardsBeforeNewCardsAndRestoresIt() {
        UUID userId = authenticateUser();
        Topic topic = topic(userId, "Java");
        ReviewCard due = card(userId, topic, "Due", true);
        card(userId, topic, "New 1", false);
        card(userId, topic, "New 2", false);
        card(userId, topic, "New 3", false);
        card(userId, topic, "New 4", false);
        card(userId, topic, "New 5", false);

        StudyPlanPracticeService service = service();
        StudySessionResponse created = service.createPlan(new CreatePlanRequest(topic.getId(), 5));
        StudySessionResponse restored = service.session();

        assertThat(created.todayNewQuota()).isEqualTo(1);
        assertThat(created.currentItem().itemType()).isEqualTo(StudyPlanItemType.DUE);
        assertThat(created.currentItem().reviewCard().id()).isEqualTo(due.getId());
        assertThat(created.totalCount()).isEqualTo(2);
        assertThat(restored.currentItem().id()).isEqualTo(created.currentItem().id());
    }

    @Test
    void skippedDueCardDoesNotReturnTodayButStillCountsAsBacklog() {
        UUID userId = authenticateUser();
        Topic topic = topic(userId, "Database");
        card(userId, topic, "Due", true);
        card(userId, topic, "New", false);

        StudyPlanPracticeService service = service();
        StudySessionResponse session = service.createPlan(new CreatePlanRequest(topic.getId(), 5));
        StudySessionResponse afterSkip = service.skipItem(session.currentItem().id());

        assertThat(afterSkip.currentItem().itemType()).isEqualTo(StudyPlanItemType.NEW);
        assertThat(afterSkip.duePendingCount()).isZero();
        assertThat(afterSkip.dueBacklogCount()).isEqualTo(1);
    }

    @Test
    void reviewingNewCardCompletesTodayAndAdvanceDayCreatesNextQueue() {
        UUID userId = authenticateUser();
        Topic topic = topic(userId, "Spring");
        card(userId, topic, "New 1", false);
        card(userId, topic, "New 2", false);

        StudyPlanPracticeService service = service();
        StudySessionResponse firstDay = service.createPlan(new CreatePlanRequest(topic.getId(), 5));
        StudySessionResponse completed = service.reviewItem(
            firstDay.currentItem().id(),
            new ReviewPlanItemRequest(MemoryGrade.GOOD, 1_200L)
        );
        StudySessionResponse secondDay = service.advanceDay(completed.plan().id());

        assertThat(completed.completed()).isTrue();
        assertThat(completed.todayNewCompleted()).isEqualTo(1);
        assertThat(secondDay.dayNumber()).isEqualTo(2);
        assertThat(secondDay.currentItem().itemType()).isEqualTo(StudyPlanItemType.NEW);
        assertThat(reviewLogRepository.count()).isEqualTo(1);
        assertThat(reviewCardRepository.findByUserId(userId).stream().filter(card -> card.getReviewCount() > 0)).hasSize(1);
    }

    @Test
    void resetPlanArchivesQueueAndResetsCards() {
        UUID userId = authenticateUser();
        Topic topic = topic(userId, "Redis");
        card(userId, topic, "Reviewed", true);

        StudyPlanPracticeService service = service();
        StudySessionResponse session = service.createPlan(new CreatePlanRequest(topic.getId(), 5));
        StudySessionResponse reset = service.resetPlan(session.plan().id());

        assertThat(reset.plan().id()).isNotEqualTo(session.plan().id());
        assertThat(studyPlanRepository.findById(session.plan().id()).orElseThrow().getStatus()).isEqualTo(StudyPlanStatus.ARCHIVED);
        ReviewCard resetCard = reviewCardRepository.findByUserId(userId).get(0);
        assertThat(resetCard.getReviewCount()).isZero();
        assertThat(resetCard.getMemoryState()).isEqualTo(MemoryState.NEW);
        assertThat(resetCard.getFsrsCardJson()).isNull();
    }

    private StudyPlanPracticeService service() {
        return new StudyPlanPracticeService(
            studyPlanRepository,
            studyPlanDayRepository,
            studyPlanItemRepository,
            reviewCardRepository,
            reviewLogRepository,
            topicRepository,
            new ReviewScheduler()
        );
    }

    private UUID authenticateUser() {
        UUID userId = UUID.randomUUID();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
            new AuthPrincipal(userId, userId + "@example.com"),
            null,
            List.of()
        ));
        SecurityContextHolder.setContext(context);
        return userId;
    }

    private Topic topic(UUID userId, String name) {
        Topic topic = new Topic();
        topic.setUserId(userId);
        topic.setName(name);
        topic.setSlug(name.toLowerCase());
        topic.setPath(name);
        topic.setSortOrder(0);
        return topicRepository.save(topic);
    }

    private ReviewCard card(UUID userId, Topic topic, String stem, boolean reviewedDue) {
        Question question = new Question();
        question.setUserId(userId);
        question.setCanonicalKey(UUID.randomUUID().toString());
        question.setStemMd(stem);
        question.setAnswerMd("Answer");
        question = questionRepository.save(question);

        QuestionTopic questionTopic = new QuestionTopic();
        questionTopic.setQuestionId(question.getId());
        questionTopic.setTopicId(topic.getId());
        questionTopicRepository.save(questionTopic);

        ReviewCard card = new ReviewCard();
        card.setUserId(userId);
        card.setQuestion(question);
        card.setDueAt(reviewedDue ? Instant.now().minusSeconds(3600) : Instant.now());
        if (reviewedDue) {
            card.setMemoryState(MemoryState.REMEMBERED);
            card.setReviewCount(1);
            card.setLastReviewAt(Instant.now().minusSeconds(86_400));
            card.setStability(2.0);
            card.setDifficulty(5.0);
        }
        return reviewCardRepository.save(card);
    }
}
