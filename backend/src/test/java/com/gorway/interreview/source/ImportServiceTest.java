package com.gorway.interreview.source;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gorway.interreview.ai.ChatModelClient;
import com.gorway.interreview.ai.EmbeddingClient;
import com.gorway.interreview.ai.QuestionCard;
import com.gorway.interreview.ai.QuestionExtractionResult;
import com.gorway.interreview.ai.QuestionExtractionService;
import com.gorway.interreview.ai.QuestionMergeDecisionService;
import com.gorway.interreview.auth.AuthPrincipal;
import com.gorway.interreview.common.RedisRateLimitService;
import com.gorway.interreview.config.AppProperties;
import com.gorway.interreview.practice.PracticeDtos.UpdateAnswerRequest;
import com.gorway.interreview.practice.ReviewCardRepository;
import com.gorway.interreview.practice.ReviewLogRepository;
import com.gorway.interreview.practice.PracticeService;
import com.gorway.interreview.question.Question;
import com.gorway.interreview.question.QuestionEmbeddingRepository;
import com.gorway.interreview.question.QuestionRepository;
import com.gorway.interreview.question.QuestionTopicRepository;
import com.gorway.interreview.question.QuestionVectorRepository;
import com.gorway.interreview.question.SimilarQuestionCandidate;
import com.gorway.interreview.question.VectorSql;
import com.gorway.interreview.source.ImportDtos.ImportResponse;
import com.gorway.interreview.source.ImportDtos.ImportTextRequest;
import com.gorway.interreview.topic.TopicRepository;
import com.gorway.interreview.topic.TopicService;
import com.gorway.interreview.topic.TopicTreeCache;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;

@DataJpaTest(properties = {
    "spring.flyway.enabled=false",
    "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
class ImportServiceTest {

    @Autowired
    private SourceDocumentRepository sourceDocumentRepository;

    @Autowired
    private SourceSegmentRepository sourceSegmentRepository;

    @Autowired
    private SourceQuestionRepository sourceQuestionRepository;

    @Autowired
    private ImportJobRepository importJobRepository;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private QuestionTopicRepository questionTopicRepository;

    @Autowired
    private QuestionEmbeddingRepository questionEmbeddingRepository;

    @Autowired
    private ReviewCardRepository reviewCardRepository;

    @Autowired
    private ReviewLogRepository reviewLogRepository;

    @Autowired
    private TopicRepository topicRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void commitsProgressAfterEachSegment() {
        UUID userId = authenticateUser();
        RecordingExtractor extractor = new RecordingExtractor(importJobRepository);
        ImportService service = service(extractor, new DisabledEmbeddingClient());

        ImportResponse response = service.importText(new ImportTextRequest(
            "Java basics",
            "# A\n问题：A?\n答案：A\n# B\n问题：B?\n答案：B"
        ));

        ImportJob job = importJobRepository.findById(response.jobId()).orElseThrow();
        assertThat(job.getStatus()).isEqualTo(ImportStatus.COMPLETED);
        assertThat(job.getProgress()).isEqualTo(100);
        assertThat(job.getProcessedSegments()).isEqualTo(2);
        assertThat(extractor.observedProgress()).containsExactly(0, 50);
        assertThat(sourceSegmentRepository.count()).isEqualTo(2);
        assertThat(questionRepository.count()).isEqualTo(2);
        assertThat(sourceQuestionRepository.count()).isEqualTo(2);
        assertThat(reviewCardRepository.findByUserId(userId)).hasSize(2);
    }

    @Test
    void marksJobFailedWhenSegmentProcessingFails() {
        authenticateUser();
        ImportService service = service(markdown -> {
            throw new IllegalStateException("extract failed");
        }, new DisabledEmbeddingClient());

        ImportResponse response = service.importText(new ImportTextRequest("Broken", "问题：会失败吗？"));

        ImportJob job = importJobRepository.findById(response.jobId()).orElseThrow();
        SourceDocument document = sourceDocumentRepository.findById(response.documentId()).orElseThrow();
        assertThat(job.getStatus()).isEqualTo(ImportStatus.FAILED);
        assertThat(job.getErrorMessage()).contains("extract failed");
        assertThat(document.getImportStatus()).isEqualTo(ImportStatus.FAILED);
    }

    @Test
    void deletesQuestionOnlyAfterAllSourceDocumentsAreDeleted() {
        UUID userId = authenticateUser();
        ImportService service = service(markdown -> new QuestionExtractionResult(
            List.of(new QuestionCard("Shared question", "Shared answer", List.of(), "unknown", false)),
            null
        ), new DisabledEmbeddingClient());

        ImportResponse first = service.importText(new ImportTextRequest("First", "问题：共享？\n答案：是"));
        ImportResponse second = service.importText(new ImportTextRequest("Second", "问题：共享？\n答案：是"));

        assertThat(sourceDocumentRepository.count()).isEqualTo(2);
        assertThat(sourceQuestionRepository.count()).isEqualTo(2);
        assertThat(questionRepository.count()).isEqualTo(1);
        assertThat(reviewCardRepository.findByUserId(userId)).hasSize(1);

        service.deleteDocument(first.documentId());

        assertThat(sourceDocumentRepository.count()).isEqualTo(1);
        assertThat(sourceQuestionRepository.count()).isEqualTo(1);
        assertThat(questionRepository.count()).isEqualTo(1);
        assertThat(reviewCardRepository.findByUserId(userId)).hasSize(1);

        service.deleteDocument(second.documentId());

        assertThat(sourceDocumentRepository.count()).isZero();
        assertThat(sourceSegmentRepository.count()).isZero();
        assertThat(sourceQuestionRepository.count()).isZero();
        assertThat(importJobRepository.count()).isZero();
        // question and review card survive because the user still has a review card
        assertThat(questionRepository.count()).isEqualTo(1);
        assertThat(reviewCardRepository.findByUserId(userId)).hasSize(1);

        // question is fully deleted only after the user removes the review card
        practiceService().deleteQuestion(questionRepository.findAll().get(0).getId());
        assertThat(questionRepository.count()).isZero();
        assertThat(reviewCardRepository.findByUserId(userId)).isEmpty();
    }

    @Test
    void skipsNewQuestionsWithoutAnswerButKeepsAnsweredMatches() {
        UUID userId = authenticateUser();
        ImportService answeredService = service(markdown -> new QuestionExtractionResult(
            List.of(new QuestionCard("Answered question", "Known answer", List.of(), "unknown", false)),
            null
        ), new DisabledEmbeddingClient());
        ImportService blankService = service(markdown -> new QuestionExtractionResult(
            List.of(
                new QuestionCard("Answered question", "", List.of(), "unknown", false),
                new QuestionCard("Blank new question", "", List.of(), "unknown", false)
            ),
            null
        ), new DisabledEmbeddingClient());

        answeredService.importText(new ImportTextRequest("Answered", "问题：有答案？\n答案：有"));
        blankService.importText(new ImportTextRequest("Blank", "问题：有答案？\n问题：新空题？"));

        assertThat(questionRepository.count()).isEqualTo(1);
        Question keptQuestion = questionRepository.findAll().get(0);
        assertThat(keptQuestion.getStemMd()).isEqualTo("Answered question");
        assertThat(keptQuestion.getAnswerMd()).isEqualTo("Known answer");
        assertThat(sourceQuestionRepository.count()).isEqualTo(2);
        assertThat(reviewCardRepository.findByUserId(userId)).hasSize(1);
    }

    @Test
    void sameQuestionImportedByDifferentUsersCreatesPrivateQuestions() {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        ImportService service = service(markdown -> new QuestionExtractionResult(
            List.of(new QuestionCard("Shared question", "Shared answer", List.of(), "unknown", false)),
            null
        ), new DisabledEmbeddingClient());
        PracticeService practiceService = practiceService();

        authenticateUser(alice);
        service.importText(new ImportTextRequest("Alice notes", "问题：共享？\n答案：A"));
        Question aliceQuestion = onlyQuestionForUser(alice);

        authenticateUser(bob);
        service.importText(new ImportTextRequest("Bob notes", "问题：共享？\n答案：B"));
        Question bobQuestion = onlyQuestionForUser(bob);

        assertThat(questionRepository.count()).isEqualTo(2);
        assertThat(aliceQuestion.getId()).isNotEqualTo(bobQuestion.getId());
        assertThat(reviewCardRepository.findByUserId(alice)).hasSize(1);
        assertThat(reviewCardRepository.findByUserId(bob)).hasSize(1);

        authenticateUser(alice);
        practiceService.updateQuestionAnswer(aliceQuestion.getId(), new UpdateAnswerRequest("Alice private answer"));

        assertThat(questionRepository.findById(bobQuestion.getId()).orElseThrow().getAnswerMd()).isEqualTo("Shared answer");

        practiceService.deleteQuestion(aliceQuestion.getId());

        assertThat(questionRepository.findById(aliceQuestion.getId())).isEmpty();
        assertThat(questionRepository.findById(bobQuestion.getId())).isPresent();
        assertThat(reviewCardRepository.findByUserId(bob)).hasSize(1);
    }

    @Test
    void blankQuestionDoesNotReuseAnotherUsersAnsweredQuestion() {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        ImportService answeredService = service(markdown -> new QuestionExtractionResult(
            List.of(new QuestionCard("Answered question", "Known answer", List.of(), "unknown", false)),
            null
        ), new DisabledEmbeddingClient());
        ImportService blankService = service(markdown -> new QuestionExtractionResult(
            List.of(new QuestionCard("Answered question", "", List.of(), "unknown", false)),
            null
        ), new DisabledEmbeddingClient());

        authenticateUser(alice);
        answeredService.importText(new ImportTextRequest("Alice answered", "问题：有答案？\n答案：有"));

        authenticateUser(bob);
        blankService.importText(new ImportTextRequest("Bob blank", "问题：有答案？"));

        assertThat(questionRepository.count()).isEqualTo(1);
        assertThat(reviewCardRepository.findByUserId(alice)).hasSize(1);
        assertThat(reviewCardRepository.findByUserId(bob)).isEmpty();
        assertThat(sourceQuestionRepository.count()).isEqualTo(1);
    }

    @Test
    void importCreatesTopicsPerUserAndTopicTreeIsScoped() {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        ImportService service = service(markdown -> new QuestionExtractionResult(
            List.of(new QuestionCard("Database question", "Database answer", List.of("数据库"), "unknown", false)),
            null
        ), new DisabledEmbeddingClient());
        TopicService topicService = new TopicService(topicRepository, topicTreeCache());

        authenticateUser(alice);
        service.importText(new ImportTextRequest("Alice database", "问题：数据库？\n答案：A"));

        authenticateUser(bob);
        service.importText(new ImportTextRequest("Bob database", "问题：数据库？\n答案：B"));

        assertThat(topicRepository.count()).isEqualTo(2);
        assertThat(topicRepository.findByUserIdOrderBySortOrderAscNameAsc(alice))
            .singleElement()
            .satisfies(topic -> {
                assertThat(topic.getName()).isEqualTo("数据库");
                assertThat(topic.getSlug()).isEqualTo("数据库");
            });
        assertThat(topicRepository.findByUserIdOrderBySortOrderAscNameAsc(bob))
            .singleElement()
            .extracting("name")
            .isEqualTo("数据库");
        assertThat(questionTopicRepository.count()).isEqualTo(2);

        authenticateUser(alice);
        assertThat(topicService.tree()).singleElement().extracting("name").isEqualTo("数据库");

        authenticateUser(UUID.randomUUID());
        assertThat(topicService.tree()).isEmpty();
    }

    @Test
    void practiceTopicFilterOnlyMatchesCurrentUsersTopics() {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        ImportService service = service(markdown -> new QuestionExtractionResult(
            List.of(new QuestionCard("Java question", "Java answer", List.of("Java"), "unknown", false)),
            null
        ), new DisabledEmbeddingClient());
        PracticeService practiceService = practiceService();

        authenticateUser(alice);
        service.importText(new ImportTextRequest("Alice Java", "问题：Java？\n答案：A"));
        UUID aliceTopicId = topicRepository.findByUserIdOrderBySortOrderAscNameAsc(alice).get(0).getId();

        authenticateUser(bob);
        service.importText(new ImportTextRequest("Bob Java", "问题：Java？\n答案：B"));
        UUID bobTopicId = topicRepository.findByUserIdOrderBySortOrderAscNameAsc(bob).get(0).getId();

        authenticateUser(alice);
        assertThat(practiceService.next(List.of(aliceTopicId), true, 0)).isNotNull();
        assertThat(practiceService.next(List.of(bobTopicId), true, 0)).isNull();
    }

    @Test
    void semanticMergeSearchIsScopedToCurrentUser() {
        UUID userId = authenticateUser();
        ImportService initialService = service(markdown -> new QuestionExtractionResult(
            List.of(new QuestionCard("Original question", "Original answer", List.of(), "unknown", false)),
            null
        ), new DisabledEmbeddingClient());
        initialService.importText(new ImportTextRequest("Original", "问题：原题？\n答案：原答案"));
        Question existingQuestion = onlyQuestionForUser(userId);

        RecordingQuestionVectorRepository vectorRepository = new RecordingQuestionVectorRepository(List.of(
            new SimilarQuestionCandidate(existingQuestion.getId(), existingQuestion.getStemMd(), existingQuestion.getAnswerMd(), 0.05)
        ));
        ImportService semanticService = service(
            markdown -> new QuestionExtractionResult(
                List.of(new QuestionCard("Original question phrased differently", "New answer", List.of(), "unknown", false)),
                null
            ),
            new FixedEmbeddingClient(),
            vectorRepository,
            new QuestionMergeDecisionService(new MergeChatModelClient(), new ObjectMapper())
        );

        semanticService.importText(new ImportTextRequest("Semantic", "问题：语义相似？\n答案：新答案"));

        assertThat(vectorRepository.observedUserIds()).containsExactly(userId);
        assertThat(questionRepository.count()).isEqualTo(1);
        assertThat(sourceQuestionRepository.count()).isEqualTo(2);
        assertThat(questionRepository.findById(existingQuestion.getId()).orElseThrow().getOccurrenceCount()).isEqualTo(2);
    }

    private ImportService service(QuestionExtractionService extractionService, EmbeddingClient embeddingClient) {
        ObjectMapper objectMapper = new ObjectMapper();
        return service(
            extractionService,
            embeddingClient,
            new QuestionVectorRepository(jdbcTemplate, new VectorSql()),
            new QuestionMergeDecisionService(new DisabledChatModelClient(), objectMapper)
        );
    }

    private ImportService service(
        QuestionExtractionService extractionService,
        EmbeddingClient embeddingClient,
        QuestionVectorRepository questionVectorRepository,
        QuestionMergeDecisionService questionMergeDecisionService
    ) {
        ObjectMapper objectMapper = new ObjectMapper();
        AppProperties appProperties = new AppProperties();
        return new ImportService(
            sourceDocumentRepository,
            sourceSegmentRepository,
            sourceQuestionRepository,
            importJobRepository,
            new MarkdownSegmenter(),
            extractionService,
            questionRepository,
            questionTopicRepository,
            questionEmbeddingRepository,
            questionVectorRepository,
            reviewCardRepository,
            reviewLogRepository,
            topicRepository,
            embeddingClient,
            questionMergeDecisionService,
            objectMapper,
            appProperties,
            new SyncTaskExecutor(),
            transactionManager,
            new RedisRateLimitService(null),
            new ImportJobStatusCache(null, objectMapper, appProperties),
            new TopicTreeCache(null, objectMapper, appProperties)
        );
    }

    private TopicTreeCache topicTreeCache() {
        return new TopicTreeCache(null, new ObjectMapper(), new AppProperties());
    }

    private PracticeService practiceService() {
        return new PracticeService(
            reviewCardRepository,
            reviewLogRepository,
            questionRepository,
            questionTopicRepository,
            questionEmbeddingRepository,
            sourceQuestionRepository,
            new com.gorway.interreview.practice.ReviewScheduler()
        );
    }

    private UUID authenticateUser() {
        UUID userId = UUID.randomUUID();
        authenticateUser(userId);
        return userId;
    }

    private void authenticateUser(UUID userId) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
            new AuthPrincipal(userId, userId + "@example.com"),
            null,
            List.of()
        ));
        SecurityContextHolder.setContext(context);
    }

    private Question onlyQuestionForUser(UUID userId) {
        return questionRepository.findAll().stream()
            .filter(question -> question.getUserId().equals(userId))
            .reduce((first, second) -> {
                throw new AssertionError("Expected one question for user " + userId);
            })
            .orElseThrow();
    }

    private static class RecordingExtractor implements QuestionExtractionService {
        private final ImportJobRepository importJobRepository;
        private final List<Integer> observedProgress = new ArrayList<>();
        private int questionNumber = 0;

        RecordingExtractor(ImportJobRepository importJobRepository) {
            this.importJobRepository = importJobRepository;
        }

        @Override
        public QuestionExtractionResult extract(String segmentMarkdown) {
            ImportJob job = importJobRepository.findAll().get(0);
            observedProgress.add(job.getProgress());
            questionNumber++;
            return new QuestionExtractionResult(
                List.of(new QuestionCard("Question " + questionNumber, "Answer " + questionNumber, List.of(), "unknown", false)),
                null
            );
        }

        List<Integer> observedProgress() {
            return observedProgress;
        }
    }

    private static class DisabledEmbeddingClient implements EmbeddingClient {
        @Override
        public boolean isConfigured() {
            return false;
        }

        @Override
        public Optional<EmbeddingResult> embed(String input) {
            return Optional.empty();
        }
    }

    private static class FixedEmbeddingClient implements EmbeddingClient {
        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public Optional<EmbeddingResult> embed(String input) {
            return Optional.of(new EmbeddingResult("test-provider", "test-model", 3, List.of(0.1, 0.2, 0.3)));
        }
    }

    private class RecordingQuestionVectorRepository extends QuestionVectorRepository {
        private final List<SimilarQuestionCandidate> candidates;
        private final List<UUID> observedUserIds = new ArrayList<>();

        RecordingQuestionVectorRepository(List<SimilarQuestionCandidate> candidates) {
            super(jdbcTemplate, new VectorSql());
            this.candidates = candidates;
        }

        @Override
        public void upsertVector(UUID questionId, List<Double> vector) {
        }

        @Override
        public List<SimilarQuestionCandidate> findNearest(UUID userId, List<Double> vector, int limit, double maxDistance) {
            observedUserIds.add(userId);
            return candidates;
        }

        List<UUID> observedUserIds() {
            return observedUserIds;
        }
    }

    private static class DisabledChatModelClient implements ChatModelClient {
        @Override
        public boolean isConfigured() {
            return false;
        }

        @Override
        public Optional<String> chatJson(String systemPrompt, String userPrompt) {
            return Optional.empty();
        }
    }

    private static class MergeChatModelClient implements ChatModelClient {
        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public Optional<String> chatJson(String systemPrompt, String userPrompt) {
            return Optional.of("""
                {"decision":"MERGE","confidence":0.92,"reason":"same question"}
                """);
        }
    }
}
