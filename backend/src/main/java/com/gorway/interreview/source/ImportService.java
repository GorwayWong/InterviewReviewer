package com.gorway.interreview.source;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gorway.interreview.ai.EmbeddingClient;
import com.gorway.interreview.ai.MergeDecision;
import com.gorway.interreview.ai.QuestionCard;
import com.gorway.interreview.ai.QuestionExtractionResult;
import com.gorway.interreview.ai.QuestionExtractionService;
import com.gorway.interreview.ai.QuestionMergeDecision;
import com.gorway.interreview.ai.QuestionMergeDecisionService;
import com.gorway.interreview.auth.Hashing;
import com.gorway.interreview.auth.SecurityUtils;
import com.gorway.interreview.common.ApiException;
import com.gorway.interreview.common.RedisRateLimitService;
import com.gorway.interreview.config.AppProperties;
import com.gorway.interreview.practice.ReviewCard;
import com.gorway.interreview.practice.ReviewCardRepository;
import com.gorway.interreview.practice.ReviewLogRepository;
import com.gorway.interreview.question.Question;
import com.gorway.interreview.question.QuestionEmbedding;
import com.gorway.interreview.question.QuestionEmbeddingRepository;
import com.gorway.interreview.question.QuestionRepository;
import com.gorway.interreview.question.QuestionTopic;
import com.gorway.interreview.question.QuestionTopicRepository;
import com.gorway.interreview.question.QuestionVectorRepository;
import com.gorway.interreview.question.SimilarQuestionCandidate;
import com.gorway.interreview.source.ImportDtos.ImportJobResponse;
import com.gorway.interreview.source.ImportDtos.ImportResponse;
import com.gorway.interreview.source.ImportDtos.ImportTextRequest;
import com.gorway.interreview.source.ImportDtos.SourceDocumentResponse;
import com.gorway.interreview.topic.Topic;
import com.gorway.interreview.topic.TopicRepository;
import com.gorway.interreview.topic.TopicTreeCache;
import java.text.Normalizer;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ImportService {

    private final SourceDocumentRepository sourceDocumentRepository;
    private final SourceSegmentRepository sourceSegmentRepository;
    private final SourceQuestionRepository sourceQuestionRepository;
    private final ImportJobRepository importJobRepository;
    private final MarkdownSegmenter markdownSegmenter;
    private final QuestionExtractionService questionExtractionService;
    private final QuestionRepository questionRepository;
    private final QuestionTopicRepository questionTopicRepository;
    private final QuestionEmbeddingRepository questionEmbeddingRepository;
    private final QuestionVectorRepository questionVectorRepository;
    private final ReviewCardRepository reviewCardRepository;
    private final ReviewLogRepository reviewLogRepository;
    private final TopicRepository topicRepository;
    private final EmbeddingClient embeddingClient;
    private final QuestionMergeDecisionService questionMergeDecisionService;
    private final ObjectMapper objectMapper;
    private final AppProperties appProperties;
    private final TaskExecutor importTaskExecutor;
    private final TransactionTemplate transactionTemplate;
    private final RedisRateLimitService rateLimitService;
    private final ImportJobStatusCache importJobStatusCache;
    private final TopicTreeCache topicTreeCache;

    public ImportService(
        SourceDocumentRepository sourceDocumentRepository,
        SourceSegmentRepository sourceSegmentRepository,
        SourceQuestionRepository sourceQuestionRepository,
        ImportJobRepository importJobRepository,
        MarkdownSegmenter markdownSegmenter,
        QuestionExtractionService questionExtractionService,
        QuestionRepository questionRepository,
        QuestionTopicRepository questionTopicRepository,
        QuestionEmbeddingRepository questionEmbeddingRepository,
        QuestionVectorRepository questionVectorRepository,
        ReviewCardRepository reviewCardRepository,
        ReviewLogRepository reviewLogRepository,
        TopicRepository topicRepository,
        EmbeddingClient embeddingClient,
        QuestionMergeDecisionService questionMergeDecisionService,
        ObjectMapper objectMapper,
        AppProperties appProperties,
        TaskExecutor importTaskExecutor,
        PlatformTransactionManager transactionManager,
        RedisRateLimitService rateLimitService,
        ImportJobStatusCache importJobStatusCache,
        TopicTreeCache topicTreeCache
    ) {
        this.sourceDocumentRepository = sourceDocumentRepository;
        this.sourceSegmentRepository = sourceSegmentRepository;
        this.sourceQuestionRepository = sourceQuestionRepository;
        this.importJobRepository = importJobRepository;
        this.markdownSegmenter = markdownSegmenter;
        this.questionExtractionService = questionExtractionService;
        this.questionRepository = questionRepository;
        this.questionTopicRepository = questionTopicRepository;
        this.questionEmbeddingRepository = questionEmbeddingRepository;
        this.questionVectorRepository = questionVectorRepository;
        this.reviewCardRepository = reviewCardRepository;
        this.reviewLogRepository = reviewLogRepository;
        this.topicRepository = topicRepository;
        this.embeddingClient = embeddingClient;
        this.questionMergeDecisionService = questionMergeDecisionService;
        this.objectMapper = objectMapper;
        this.appProperties = appProperties;
        this.importTaskExecutor = importTaskExecutor;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.rateLimitService = rateLimitService;
        this.importJobStatusCache = importJobStatusCache;
        this.topicTreeCache = topicTreeCache;
    }

    public ImportResponse importText(ImportTextRequest request) {
        UUID userId = SecurityUtils.currentUserId();
        rateLimitService.requireAllowed(
            "import:text:" + userId,
            appProperties.getRateLimit().getImportText(),
            "Too many imports, please try again later"
        );
        SourceDocument document = new SourceDocument();
        document.setUserId(userId);
        document.setTitle(request.title().trim());
        document.setRawMarkdown(request.markdown());
        document.setSha256(Hashing.sha256(request.markdown()));
        sourceDocumentRepository.saveAndFlush(document);

        ImportJob job = new ImportJob();
        job.setUserId(userId);
        job.setDocumentId(document.getId());
        importJobRepository.saveAndFlush(job);
        importJobStatusCache.put(job);

        importTaskExecutor.execute(() -> process(job.getId()));
        return new ImportResponse(job.getId(), document.getId());
    }

    public ImportJobResponse getJob(UUID jobId) {
        UUID userId = SecurityUtils.currentUserId();
        ImportJobResponse cached = importJobStatusCache.get(jobId, userId).orElse(null);
        if (cached != null) {
            return cached;
        }
        ImportJob job = importJobRepository.findById(jobId)
            .orElseThrow(() -> ApiException.notFound("Import job not found"));
        if (!job.getUserId().equals(userId)) {
            throw ApiException.forbidden("Import job belongs to another user");
        }
        importJobStatusCache.put(job);
        return ImportJobResponse.from(job);
    }

    @Transactional(readOnly = true)
    public ImportJobResponse getLatestJob() {
        UUID userId = SecurityUtils.currentUserId();
        return importJobRepository.findFirstByUserIdOrderByCreatedAtDesc(userId)
            .map(ImportJobResponse::from)
            .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<SourceDocumentResponse> listDocuments() {
        UUID userId = SecurityUtils.currentUserId();
        return sourceDocumentRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
            .map(document -> SourceDocumentResponse.from(
                document,
                sourceQuestionRepository.countByDocumentId(document.getId()),
                importJobRepository.findFirstByDocumentIdOrderByCreatedAtDesc(document.getId())
                    .map(ImportJob::getId)
                    .orElse(null)
            ))
            .toList();
    }

    @Transactional
    public void deleteDocument(UUID documentId) {
        UUID userId = SecurityUtils.currentUserId();
        SourceDocument document = sourceDocumentRepository.findById(documentId)
            .orElseThrow(() -> ApiException.notFound("Source document not found"));
        if (!document.getUserId().equals(userId)) {
            throw ApiException.forbidden("Source document belongs to another user");
        }
        if (importJobRepository.existsByDocumentIdAndStatusIn(documentId, List.of(ImportStatus.PENDING, ImportStatus.PROCESSING))) {
            throw ApiException.badRequest("Import job is still running");
        }

        List<UUID> questionIds = sourceQuestionRepository.findQuestionIdsByDocumentId(documentId);
        sourceQuestionRepository.deleteByDocumentId(documentId);
        sourceQuestionRepository.flush();

        sourceSegmentRepository.deleteByDocumentId(documentId);
        importJobRepository.deleteByDocumentId(documentId);
        sourceDocumentRepository.delete(document);

        for (UUID questionId : questionIds) {
            deleteQuestionIfOrphan(questionId);
        }
    }

    private void process(UUID jobId) {
        try {
            ImportContext context = transactionTemplate.execute(status -> loadContext(jobId));
            List<MarkdownSegmenter.Segment> segments = markdownSegmenter.segment(context.rawMarkdown());
            transactionTemplate.execute(status -> {
                initializeJob(context, segments.size());
                return null;
            });
            if (segments.isEmpty()) {
                return;
            }
            for (MarkdownSegmenter.Segment segment : segments) {
                SegmentResult result = processSegmentOutsideTransaction(context.userId(), segment);
                transactionTemplate.execute(status -> {
                    persistSegmentResult(context, result);
                    return null;
                });
            }
            transactionTemplate.execute(status -> {
                completeJob(context);
                return null;
            });
        } catch (RuntimeException exception) {
            transactionTemplate.execute(status -> {
                markFailed(jobId, exception);
                return null;
            });
        }
    }

    private ImportContext loadContext(UUID jobId) {
        ImportJob job = importJobRepository.findById(jobId)
            .orElseThrow(() -> ApiException.notFound("Import job not found"));
        SourceDocument document = sourceDocumentRepository.findById(job.getDocumentId())
            .orElseThrow(() -> ApiException.notFound("Source document not found"));
        return new ImportContext(job.getId(), document.getId(), document.getUserId(), document.getRawMarkdown());
    }

    private void initializeJob(ImportContext context, int totalSegments) {
        ImportJob job = importJobRepository.findById(context.jobId())
            .orElseThrow(() -> ApiException.notFound("Import job not found"));
        SourceDocument document = sourceDocumentRepository.findById(context.documentId())
            .orElseThrow(() -> ApiException.notFound("Source document not found"));
        job.setStatus(ImportStatus.PROCESSING);
        document.setImportStatus(ImportStatus.PROCESSING);
        job.setTotalSegments(totalSegments);
        job.setProcessedSegments(0);
        job.setProgress(0);
        if (totalSegments == 0) {
            job.setStatus(ImportStatus.COMPLETED);
            job.setProgress(100);
            document.setImportStatus(ImportStatus.COMPLETED);
        }
        importJobStatusCache.put(job);
    }

    private SegmentResult processSegmentOutsideTransaction(UUID userId, MarkdownSegmenter.Segment segment) {
        QuestionExtractionResult extraction = questionExtractionService.extract(segment.rawMd());
        List<PreparedQuestion> questions = extraction.questions().stream()
            .map(QuestionCard::normalized)
            .map(card -> prepareQuestion(userId, card))
            .flatMap(Optional::stream)
            .toList();
        return new SegmentResult(segment, extraction, questions);
    }

    private void persistSegmentResult(ImportContext context, SegmentResult result) {
        ImportJob job = importJobRepository.findById(context.jobId())
            .orElseThrow(() -> ApiException.notFound("Import job not found"));
        SourceSegment sourceSegment = saveSegment(context.documentId(), result.segment());
        for (PreparedQuestion question : result.questions()) {
            upsertQuestion(context, question);
        }
        sourceSegment.setLlmStatus(result.extraction().warning() == null ? "OK" : result.extraction().warning());
        job.appendWarning(result.extraction().warning());
        job.setProcessedSegments(job.getProcessedSegments() + 1);
        if (job.getTotalSegments() > 0) {
            job.setProgress(Math.min(99, job.getProcessedSegments() * 100 / job.getTotalSegments()));
        }
        importJobStatusCache.put(job);
    }

    private void completeJob(ImportContext context) {
        ImportJob job = importJobRepository.findById(context.jobId())
            .orElseThrow(() -> ApiException.notFound("Import job not found"));
        SourceDocument document = sourceDocumentRepository.findById(context.documentId())
            .orElseThrow(() -> ApiException.notFound("Source document not found"));
        job.setProgress(100);
        job.setStatus(ImportStatus.COMPLETED);
        document.setImportStatus(ImportStatus.COMPLETED);
        importJobStatusCache.put(job);
    }

    private SourceSegment saveSegment(UUID documentId, MarkdownSegmenter.Segment segment) {
        SourceSegment sourceSegment = new SourceSegment();
        sourceSegment.setDocumentId(documentId);
        sourceSegment.setSegmentIndex(segment.index());
        sourceSegment.setHeadingPath(segment.headingPath());
        sourceSegment.setRawMd(segment.rawMd());
        sourceSegment.setPlainText(segment.plainText());
        sourceSegment.setExactHash(segment.exactHash());
        return sourceSegmentRepository.save(sourceSegment);
    }

    private Optional<PreparedQuestion> prepareQuestion(UUID userId, QuestionCard card) {
        if (card.stemMd().isBlank()) {
            return Optional.empty();
        }
        String canonicalKey = canonicalKey(card.stemMd());
        Optional<Question> exactMatch = questionRepository.findByUserIdAndCanonicalKey(userId, canonicalKey);
        if (exactMatch.isPresent()) {
            if (card.answerMd().isBlank() && !hasAnswer(exactMatch.get())) {
                return Optional.empty();
            }
            return Optional.of(new PreparedQuestion(canonicalKey, card, Optional.empty(), Optional.empty()));
        }
        Optional<EmbeddingClient.EmbeddingResult> embedding = Optional.empty();
        if (embeddingClient.isConfigured()) {
            embedding = embeddingClient.embed(card.stemMd());
        }
        Optional<UUID> semanticTargetQuestionId = resolveSemanticTargetQuestionId(userId, card, embedding);
        if (card.answerMd().isBlank()) {
            boolean matchesAnsweredQuestion = semanticTargetQuestionId
                .flatMap(questionId -> questionRepository.findByIdAndUserId(questionId, userId))
                .map(this::hasAnswer)
                .orElse(false);
            if (!matchesAnsweredQuestion) {
                return Optional.empty();
            }
        }
        return Optional.of(new PreparedQuestion(canonicalKey, card, embedding, semanticTargetQuestionId));
    }

    private void upsertQuestion(ImportContext context, PreparedQuestion preparedQuestion) {
        QuestionCard card = preparedQuestion.card();
        Optional<Question> exactMatch = questionRepository.findByUserIdAndCanonicalKey(context.userId(), preparedQuestion.canonicalKey());
        Question question;
        if (exactMatch.isPresent()) {
            question = updateExisting(exactMatch.get(), card);
        } else {
            question = preparedQuestion.semanticTargetQuestionId()
                .flatMap(questionId -> questionRepository.findByIdAndUserId(questionId, context.userId()))
                .map(existing -> updateExisting(existing, card))
                .orElseGet(() -> createQuestion(context.userId(), preparedQuestion.canonicalKey(), card));
        }

        question = questionRepository.save(question);
        attachSourceQuestion(context.documentId(), question.getId());
        attachTopics(context.userId(), question, card);
        ensureReviewCard(context.userId(), question);
        ensureEmbedding(question, preparedQuestion.embedding());
    }

    private void attachSourceQuestion(UUID documentId, UUID questionId) {
        if (sourceQuestionRepository.existsByDocumentIdAndQuestionId(documentId, questionId)) {
            return;
        }
        SourceQuestion sourceQuestion = new SourceQuestion();
        sourceQuestion.setDocumentId(documentId);
        sourceQuestion.setQuestionId(questionId);
        sourceQuestionRepository.save(sourceQuestion);
    }

    private void deleteQuestionIfOrphan(UUID questionId) {
        if (sourceQuestionRepository.countByQuestionId(questionId) > 0 || !questionRepository.existsById(questionId)) {
            return;
        }
        List<UUID> reviewCardIds = reviewCardRepository.findIdsByQuestionId(questionId);
        if (!reviewCardIds.isEmpty()) {
            reviewLogRepository.deleteByReviewCardIdIn(reviewCardIds);
        }
        reviewCardRepository.deleteByQuestion_Id(questionId);
        questionTopicRepository.deleteByQuestionId(questionId);
        questionEmbeddingRepository.deleteByQuestionId(questionId);
        questionRepository.deleteById(questionId);
    }

    private Optional<UUID> resolveSemanticTargetQuestionId(UUID userId, QuestionCard card, Optional<EmbeddingClient.EmbeddingResult> embedding) {
        if (embedding.isEmpty()) {
            return Optional.empty();
        }
        List<SimilarQuestionCandidate> candidates;
        try {
            candidates = questionVectorRepository.findNearest(
                userId,
                embedding.get().vector(),
                appProperties.getAi().getEmbedding().getTopK(),
                appProperties.getAi().getEmbedding().getMaxDistance()
            );
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
        QuestionMergeDecision decision = questionMergeDecisionService.decide(card, candidates);
        if (decision.decision() != MergeDecision.MERGE || decision.targetQuestionId() == null) {
            return Optional.empty();
        }
        return Optional.of(decision.targetQuestionId());
    }

    private Question updateExisting(Question question, QuestionCard card) {
        question.setOccurrenceCount(question.getOccurrenceCount() + 1);
        if ((question.getAnswerMd() == null || question.getAnswerMd().isBlank()) && !card.answerMd().isBlank()) {
            question.setAnswerMd(card.answerMd());
        }
        return question;
    }

    private boolean hasAnswer(Question question) {
        return question.getAnswerMd() != null && !question.getAnswerMd().isBlank();
    }

    private Question createQuestion(UUID userId, String canonicalKey, QuestionCard card) {
        Question question = new Question();
        question.setUserId(userId);
        question.setCanonicalKey(canonicalKey);
        question.setStemMd(card.stemMd());
        question.setAnswerMd(card.answerMd());
        question.setDifficultyLabel(card.difficultyLabel());
        return question;
    }

    private void attachTopics(UUID userId, Question question, QuestionCard card) {
        for (String topicName : card.topics()) {
            String normalizedName = normalizeTopicName(topicName);
            if (normalizedName.isBlank()) {
                continue;
            }
            Topic topic = topicRepository.findByUserIdAndNameIgnoreCase(userId, normalizedName)
                .orElseGet(() -> createTopic(userId, normalizedName));
            if (!questionTopicRepository.existsByQuestionIdAndTopicId(question.getId(), topic.getId())) {
                QuestionTopic questionTopic = new QuestionTopic();
                questionTopic.setQuestionId(question.getId());
                questionTopic.setTopicId(topic.getId());
                questionTopic.setPrimaryTopic(true);
                questionTopicRepository.save(questionTopic);
            }
        }
    }

    private Topic createTopic(UUID userId, String name) {
        Topic topic = new Topic();
        topic.setUserId(userId);
        topic.setName(name);
        String slug = uniqueTopicSlug(userId, name);
        topic.setSlug(slug);
        topic.setPath("/" + slug);
        topic.setSortOrder(0);
        Topic savedTopic = topicRepository.save(topic);
        topicTreeCache.evict(userId);
        return savedTopic;
    }

    private String normalizeTopicName(String topicName) {
        if (topicName == null) {
            return "";
        }
        return Normalizer.normalize(topicName, Normalizer.Form.NFKC)
            .replaceAll("\\s+", " ")
            .trim();
    }

    private String uniqueTopicSlug(UUID userId, String topicName) {
        String baseSlug = topicSlug(topicName);
        String slug = baseSlug;
        int suffix = 2;
        while (topicRepository.existsByUserIdAndSlug(userId, slug)) {
            slug = baseSlug + "-" + suffix;
            suffix++;
        }
        return slug;
    }

    private String topicSlug(String topicName) {
        String slug = Normalizer.normalize(topicName, Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT)
            .replaceAll("\\s+", "-")
            .replaceAll("[^\\p{L}\\p{N}-]+", "")
            .replaceAll("-+", "-")
            .replaceAll("^-|-$", "");
        if (slug.isBlank()) {
            slug = "topic-" + Hashing.sha256(topicName).substring(0, 8);
        }
        return slug.length() <= 80 ? slug : slug.substring(0, 80).replaceAll("-$", "");
    }

    private void ensureReviewCard(UUID userId, Question question) {
        if (reviewCardRepository.existsByUserIdAndQuestionId(userId, question.getId())) {
            return;
        }
        ReviewCard card = new ReviewCard();
        card.setUserId(userId);
        card.setQuestion(question);
        card.setDueAt(Instant.now());
        reviewCardRepository.save(card);
    }

    private void ensureEmbedding(Question question, Optional<EmbeddingClient.EmbeddingResult> embeddingResult) {
        if (embeddingResult.isEmpty() || questionEmbeddingRepository.existsByQuestionId(question.getId())) {
            return;
        }
        EmbeddingClient.EmbeddingResult result = embeddingResult.get();
        try {
            QuestionEmbedding embedding = new QuestionEmbedding();
            embedding.setQuestionId(question.getId());
            embedding.setProvider(result.provider());
            embedding.setModel(result.model());
            embedding.setDimension(result.dimension());
            embedding.setEmbeddingJson(objectMapper.writeValueAsString(result.vector()));
            questionEmbeddingRepository.saveAndFlush(embedding);
            questionVectorRepository.upsertVector(question.getId(), result.vector());
        } catch (JsonProcessingException ignored) {
            // Embedding is optional in v1.
        }
    }

    private String canonicalKey(String stemMd) {
        String normalized = Normalizer.normalize(stemMd, Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT)
            .replaceAll("\\s+", " ")
            .trim();
        return Hashing.sha256(normalized);
    }

    private void markFailed(UUID jobId, RuntimeException exception) {
        importJobRepository.findById(jobId).ifPresent(job -> {
            job.setStatus(ImportStatus.FAILED);
            job.setErrorMessage(trim(exception.getMessage(), 1024));
            sourceDocumentRepository.findById(job.getDocumentId()).ifPresent(document -> document.setImportStatus(ImportStatus.FAILED));
            importJobStatusCache.put(job);
        });
    }

    private String trim(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record ImportContext(UUID jobId, UUID documentId, UUID userId, String rawMarkdown) {
    }

    private record PreparedQuestion(
        String canonicalKey,
        QuestionCard card,
        Optional<EmbeddingClient.EmbeddingResult> embedding,
        Optional<UUID> semanticTargetQuestionId
    ) {
    }

    private record SegmentResult(
        MarkdownSegmenter.Segment segment,
        QuestionExtractionResult extraction,
        List<PreparedQuestion> questions
    ) {
    }
}
