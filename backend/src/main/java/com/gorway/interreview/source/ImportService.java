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
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 文档导入的业务编排器。
 *
 * <p>一轮导入从创建 {@link SourceDocument} 和 {@link ImportJob} 开始，
 * 之后异步执行切片、抽题、去重/合并、主题挂载、复习卡创建和进度更新。
 * 这里聚合了多个下游模块，因此注释重点写业务规则和事务边界。</p>
 */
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

    /**
     * 提交纯文本 Markdown 导入任务。
     *
     * <p>接口立即返回 jobId/documentId，真正的抽题流程交给导入线程池异步执行。
     * 这样前端可以轮询 job 状态，而上传请求不会被长时间的 AI 调用占住。</p>
     */
    public ImportResponse importText(ImportTextRequest request) {
        UUID userId = SecurityUtils.currentUserId();
        rateLimitService.requireAllowed(
            "import:text:" + userId,
            appProperties.getRateLimit().getImportText(),
            "Too many imports, please try again later"
        );
        ImportResponse response = transactionTemplate.execute(status -> {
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
            return new ImportResponse(job.getId(), document.getId());
        });
        importTaskExecutor.execute(() -> process(response.jobId()));
        return response;
    }

    /**
     * 查询单个导入任务。
     *
     * <p>优先读 Redis 中的轻量状态缓存；缓存丢失时回落数据库，并再次校验 userId。
     * 这保证用户只能看到自己的导入进度。</p>
     */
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

    /**
     * 返回当前用户最近一次导入任务，供页面刷新后恢复进度条。
     */
    @Transactional(readOnly = true)
    public ImportJobResponse getLatestJob() {
        UUID userId = SecurityUtils.currentUserId();
        return importJobRepository.findFirstByUserIdOrderByCreatedAtDesc(userId)
            .map(ImportJobResponse::from)
            .orElse(null);
    }

    /**
     * 列出当前用户的资料库。
     *
     * <p>响应会附带每份资料抽出的题目数量和最近任务 id，前端据此展示导入结果、
     * 继续轮询或进入复习。</p>
     */
    @Transactional(readOnly = true)
    public List<SourceDocumentResponse> listDocuments() {
        UUID userId = SecurityUtils.currentUserId();
        List<SourceDocument> documents = sourceDocumentRepository.findByUserIdOrderByCreatedAtDesc(userId);
        if (documents.isEmpty()) {
            return List.of();
        }
        List<UUID> documentIds = documents.stream().map(SourceDocument::getId).toList();
        Map<UUID, Long> countMap = sourceQuestionRepository.countGroupedByDocumentIds(documentIds).stream()
            .collect(Collectors.toMap(row -> (UUID) row[0], row -> (Long) row[1]));
        Map<UUID, UUID> latestJobMap = importJobRepository.findLatestJobIdsByDocumentIds(documentIds).stream()
            .collect(Collectors.toMap(row -> (UUID) row[0], row -> (UUID) row[1]));
        return documents.stream()
            .map(document -> SourceDocumentResponse.from(
                document,
                countMap.getOrDefault(document.getId(), 0L),
                latestJobMap.get(document.getId())
            ))
            .toList();
    }

    /**
     * 删除资料及其导入痕迹。
     *
     * <p>正在导入的资料不能删除。删除完成后会检查每道关联题是否仍被其他资料引用；
     * 如果没有引用，才把题目、主题关联、向量和复习卡一并清掉。</p>
     */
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

    /**
     * 异步导入主流程 —— 四阶段流水线。
     *
     * <h2>四阶段概述</h2>
     * <ol>
     *   <li><b>loadContext</b>：从数据库加载 job/document 的不可变上下文</li>
     *   <li><b>segment</b>：按 Markdown 标题层级切分成独立段落</li>
     *   <li><b>逐段处理</b>：每个段落独立调用 AI/规则抽题 + 语义去重 + 落库</li>
     *   <li><b>completeJob</b>：标记任务完成，进度推到 100%</li>
     * </ol>
     *
     * <h2>事务策略</h2>
     * <p>每个阶段都在独立的短事务中运行（通过 TransactionTemplate）。
     * AI 调用（HTTP 到 DeepSeek/Embedding）在事务外执行，避免数据库连接
     * 在长达数秒的网络等待中被占用，限制连接池的并发能力。</p>
     *
     * <h2>进度可见性</h2>
     * <p>每处理完一个段落就刷新进度到 Redis 缓存和数据库，前端 1.5s 轮询即可看到实时进度。
     * 进度最高到 99%，100% 只在 completeJob 后设置，防止前端误判完成。</p>
     *
     * <h2>异常处理</h2>
     * <p>任何阶段抛出的 RuntimeException 都会被 markFailed 捕获，
     * 将任务和文档标记为 FAILED，错误消息截断后写入数据库供前端展示。</p>
     */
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

    /**
     * 读取导入所需的稳定上下文。
     *
     * <p>后续异步步骤只携带不可变 id 和原始 Markdown，避免跨线程持有 JPA 实体。</p>
     */
    private ImportContext loadContext(UUID jobId) {
        ImportJob job = importJobRepository.findById(jobId)
            .orElseThrow(() -> ApiException.notFound("Import job not found"));
        SourceDocument document = sourceDocumentRepository.findById(job.getDocumentId())
            .orElseThrow(() -> ApiException.notFound("Source document not found"));
        return new ImportContext(job.getId(), document.getId(), document.getUserId(), document.getRawMarkdown());
    }

    /**
     * 初始化任务进度。
     *
     * <p>空文档会直接完成；非空文档进入 PROCESSING，进度按片段数推进。</p>
     */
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

    /**
     * 在事务外处理单个 Markdown 片段。
     *
     * <p>这里可能访问 DeepSeek、Embedding 服务或规则抽题器，所以只生成待落库对象，
     * 不直接修改数据库。</p>
     */
    private SegmentResult processSegmentOutsideTransaction(UUID userId, MarkdownSegmenter.Segment segment) {
        QuestionExtractionResult extraction = questionExtractionService.extract(segment.rawMd());
        List<PreparedQuestion> questions = extraction.questions().stream()
            .map(QuestionCard::normalized)
            .map(card -> prepareQuestion(userId, card))
            .flatMap(Optional::stream)
            .toList();
        return new SegmentResult(segment, extraction, questions);
    }

    /**
     * 持久化一个片段的抽题结果，并刷新导入进度。
     *
     * <p>进度最多推进到 99%，最后的 100% 只由 {@link #completeJob(ImportContext)}
     * 写入，避免前端在最后一个片段落库后误判任务已经完全收尾。</p>
     */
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

    /**
     * 标记导入任务和源文档完成。
     */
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

    /**
     * 保存原文片段。
     *
     * <p>片段记录保留原始 Markdown、纯文本摘要和 hash，方便后续追溯某道题来自哪段资料。</p>
     */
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

    /**
     * 把 AI/规则抽出的题卡预处理成可落库的决策。
     *
     * <p>业务规则：</p>
     * <ul>
     *   <li>题面为空的记录直接丢弃。</li>
     *   <li>先用 canonical key 做同用户精确去重。</li>
     *   <li>配置了 Embedding 时再召回语义相近题，并交给合并裁决服务确认。</li>
     *   <li>没有答案的新题不会入库，除非它能匹配到一条已有答案的题，避免题库堆积空卡。</li>
     * </ul>
     */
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

    /**
     * 新建或更新题目，并补齐来源、主题、复习卡和向量。
     *
     * <p>精确命中优先于语义合并；语义合并只有在 LLM 裁决为 MERGE 后才会更新已有题。</p>
     */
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

    /**
     * 建立资料和题目的引用关系。
     *
     * <p>同一道题可以来自多个资料，这张关联表就是删除资料时判断题目是否仍有来源的依据。</p>
     */
    private void attachSourceQuestion(UUID documentId, UUID questionId) {
        if (sourceQuestionRepository.existsByDocumentIdAndQuestionId(documentId, questionId)) {
            return;
        }
        SourceQuestion sourceQuestion = new SourceQuestion();
        sourceQuestion.setDocumentId(documentId);
        sourceQuestion.setQuestionId(questionId);
        sourceQuestionRepository.save(sourceQuestion);
    }

    /**
     * 清理已经没有任何来源引用的题目。
     *
     * <p>这是资料删除的保护逻辑：只删除孤儿题，避免把用户从其他资料导入或复用的题一并删除。</p>
     */
    private void deleteQuestionIfOrphan(UUID questionId) {
        if (sourceQuestionRepository.countByQuestionId(questionId) > 0
            || reviewCardRepository.countByQuestion_Id(questionId) > 0
            || !questionRepository.existsById(questionId)) {
            return;
        }
        questionTopicRepository.deleteByQuestionId(questionId);
        questionEmbeddingRepository.deleteByQuestionId(questionId);
        questionRepository.deleteById(questionId);
    }

    /**
     * 根据向量召回和 LLM 裁决寻找语义合并目标。
     *
     * <p>向量距离只负责找到“可能相似”的候选；最终是否合并由
     * {@link QuestionMergeDecisionService} 判断。向量库异常时返回空，导入继续走新题路径。</p>
     */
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

    /**
     * 更新已有题的轻量信息。
     *
     * <p>重复导入会增加出现次数；只有当旧题没有答案且新题带答案时才补答案，
     * 避免 AI 重新抽取时覆盖用户已经修正过的答案。</p>
     */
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

    /**
     * 创建一条当前用户独有的题目主体。
     */
    private Question createQuestion(UUID userId, String canonicalKey, QuestionCard card) {
        Question question = new Question();
        question.setUserId(userId);
        question.setCanonicalKey(canonicalKey);
        question.setStemMd(card.stemMd());
        question.setAnswerMd(card.answerMd());
        question.setDifficultyLabel(card.difficultyLabel());
        return question;
    }

    /**
     * 按抽题结果挂载主题。
     *
     * <p>主题名先做 NFKC 和空白归一化；不存在的主题会自动创建，并刷新主题树缓存。</p>
     */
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

    /**
     * 为导入过程中发现的新主题创建用户私有节点。
     */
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

    /**
     * 统一主题名写法，减少“Java  ”和“Ｊａｖａ”等形式导致的重复主题。
     */
    private String normalizeTopicName(String topicName) {
        if (topicName == null) {
            return "";
        }
        return Normalizer.normalize(topicName, Normalizer.Form.NFKC)
            .replaceAll("\\s+", " ")
            .trim();
    }

    /**
     * 生成同用户范围内唯一的主题 slug。
     */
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

    /**
     * 将主题名转换成 URL/路径友好的 slug，纯符号名称会退回 hash 后缀。
     */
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

    /**
     * 确保题目进入练习系统。
     *
     * <p>新题的复习卡立即到期，用户导入后就能在练习页看到。</p>
     */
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

    /**
     * 保存题面向量，供后续导入做语义去重。
     *
     * <p>Embedding 是增强能力，不是导入必要条件；序列化失败时忽略，不影响题目入库。</p>
     */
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

    /**
     * 生成精确去重键。
     *
     * <p>题面先做 Unicode 归一化、大小写和空白归一化，再计算 SHA-256。
     * 这样能消除格式差异，但不会把语义不同的题强行合并。</p>
     */
    private String canonicalKey(String stemMd) {
        String normalized = Normalizer.normalize(stemMd, Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT)
            .replaceAll("\\s+", " ")
            .trim();
        return Hashing.sha256(normalized);
    }

    /**
     * 异步流程失败时同步任务和文档状态，并把错误消息截断后暴露给前端。
     */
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
