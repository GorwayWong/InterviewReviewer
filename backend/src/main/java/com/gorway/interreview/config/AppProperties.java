package com.gorway.interreview.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * app.* 配置绑定对象。
 *
 * <p>这里集中放业务可调参数：JWT 生命周期、AI 供应商、Embedding、对象存储、限流桶和缓存 TTL。
 * 默认值保证本地能启动；真正调用外部服务需要通过环境变量补齐 key 和存储配置。</p>
 */
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private final Jwt jwt = new Jwt();
    private final Auth auth = new Auth();
    private final Cors cors = new Cors();
    private final Ai ai = new Ai();
    private final Storage storage = new Storage();
    private final RateLimit rateLimit = new RateLimit();
    private final Cache cache = new Cache();

    public Jwt getJwt() {
        return jwt;
    }

    public Auth getAuth() {
        return auth;
    }

    public Cors getCors() {
        return cors;
    }

    public Ai getAi() {
        return ai;
    }

    public Storage getStorage() {
        return storage;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public Cache getCache() {
        return cache;
    }

    /**
     * JWT 与 refresh cookie 配置。
     */
    public static class Jwt {
        private String issuer = "interreview";
        private String secret = "change-me-change-me-change-me-change-me";
        private Duration accessTtl = Duration.ofMinutes(15);
        private Duration refreshTtl = Duration.ofDays(30);
        private String refreshCookieName = "refresh_token";
        private String cookieSameSite = "Lax";
        private boolean cookieSecure = false;

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public Duration getAccessTtl() {
            return accessTtl;
        }

        public void setAccessTtl(Duration accessTtl) {
            this.accessTtl = accessTtl;
        }

        public Duration getRefreshTtl() {
            return refreshTtl;
        }

        public void setRefreshTtl(Duration refreshTtl) {
            this.refreshTtl = refreshTtl;
        }

        public String getRefreshCookieName() {
            return refreshCookieName;
        }

        public void setRefreshCookieName(String refreshCookieName) {
            this.refreshCookieName = refreshCookieName;
        }

        public String getCookieSameSite() {
            return cookieSameSite;
        }

        public void setCookieSameSite(String cookieSameSite) {
            this.cookieSameSite = cookieSameSite;
        }

        public boolean isCookieSecure() {
            return cookieSecure;
        }

        public void setCookieSecure(boolean cookieSecure) {
            this.cookieSecure = cookieSecure;
        }
    }

    /**
     * 认证业务配置：冷却时间、验证码 TTL 等。
     */
    public static class Auth {
        private Duration sendCodeCooldown = Duration.ofSeconds(60);
        private Duration verificationCodeTtl = Duration.ofMinutes(10);
        private String verificationMailFrom = "";
        private String verificationMailSubject = "InterReview 注册验证码";

        public Duration getSendCodeCooldown() {
            return sendCodeCooldown;
        }

        public void setSendCodeCooldown(Duration sendCodeCooldown) {
            this.sendCodeCooldown = sendCodeCooldown;
        }

        public Duration getVerificationCodeTtl() {
            return verificationCodeTtl;
        }

        public void setVerificationCodeTtl(Duration verificationCodeTtl) {
            this.verificationCodeTtl = verificationCodeTtl;
        }

        public String getVerificationMailFrom() {
            return verificationMailFrom;
        }

        public void setVerificationMailFrom(String verificationMailFrom) {
            this.verificationMailFrom = verificationMailFrom;
        }

        public String getVerificationMailSubject() {
            return verificationMailSubject;
        }

        public void setVerificationMailSubject(String verificationMailSubject) {
            this.verificationMailSubject = verificationMailSubject;
        }
    }

    /**
     * 跨域配置。生产环境应显式配置前端域名。
     */
    public static class Cors {
        private java.util.List<String> allowedOriginPatterns = java.util.List.of(
            "http://localhost:*",
            "http://127.0.0.1:*"
        );

        public java.util.List<String> getAllowedOriginPatterns() {
            return allowedOriginPatterns;
        }

        public void setAllowedOriginPatterns(java.util.List<String> allowedOriginPatterns) {
            this.allowedOriginPatterns = allowedOriginPatterns;
        }
    }

    /**
     * AI 能力配置入口。
     */
    public static class Ai {
        private final DeepSeek deepseek = new DeepSeek();
        private final Embedding embedding = new Embedding();
        private final Http http = new Http();

        public DeepSeek getDeepseek() {
            return deepseek;
        }

        public Embedding getEmbedding() {
            return embedding;
        }

        public Http getHttp() {
            return http;
        }
    }

    /**
     * DeepSeek Chat 模型配置。
     *
     * <p>apiKey 为空时视为未启用，抽题和合并裁决会自动走降级路径。</p>
     */
    public static class DeepSeek {
        private String apiKey = "";
        private String baseUrl = "https://api.deepseek.com";
        private String model = "deepseek-v4-flash";
        private double temperature = 0.2;
        private int maxTokens = 4096;

        public boolean isEnabled() {
            return apiKey != null && !apiKey.isBlank();
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public double getTemperature() {
            return temperature;
        }

        public void setTemperature(double temperature) {
            this.temperature = temperature;
        }

        public int getMaxTokens() {
            return maxTokens;
        }

        public void setMaxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
        }
    }

    /**
     * Embedding 服务配置。
     *
     * <p>当前默认模型 BAAI/bge-m3 维度固定为 1024，维度不匹配会导致 pgvector 数据不可比较。</p>
     */
    public static class Embedding {
        public static final int REQUIRED_DIMENSION = 1024;

        private boolean enabled = false;
        private String apiKey = "";
        private String baseUrl = "https://api.siliconflow.cn/v1";
        private String model = "BAAI/bge-m3";
        private int dimension = REQUIRED_DIMENSION;
        private int topK = 5;
        private double maxDistance = 0.28;

        public boolean isUsable() {
            return enabled && apiKey != null && !apiKey.isBlank() && baseUrl != null && !baseUrl.isBlank();
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public int getDimension() {
            return dimension;
        }

        public void setDimension(Integer dimension) {
            if (dimension != null && dimension != REQUIRED_DIMENSION) {
                throw new IllegalArgumentException("Embedding dimension is fixed at " + REQUIRED_DIMENSION + " for BAAI/bge-m3");
            }
            this.dimension = REQUIRED_DIMENSION;
        }

        public int getTopK() {
            return topK;
        }

        public void setTopK(int topK) {
            this.topK = topK;
        }

        public double getMaxDistance() {
            return maxDistance;
        }

        public void setMaxDistance(double maxDistance) {
            this.maxDistance = maxDistance;
        }
    }

    /**
     * AI HTTP 调用的超时和重试配置。
     */
    public static class Http {
        private Duration connectTimeout = Duration.ofSeconds(5);
        private Duration readTimeout = Duration.ofSeconds(60);
        private int maxAttempts = 2;
        private Duration retryBackoff = Duration.ofSeconds(1);

        public Duration getConnectTimeout() {
            return connectTimeout;
        }

        public void setConnectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
        }

        public Duration getReadTimeout() {
            return readTimeout;
        }

        public void setReadTimeout(Duration readTimeout) {
            this.readTimeout = readTimeout;
        }

        public int getMaxAttempts() {
            return Math.max(1, maxAttempts);
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }

        public Duration getRetryBackoff() {
            return retryBackoff;
        }

        public void setRetryBackoff(Duration retryBackoff) {
            this.retryBackoff = retryBackoff;
        }
    }

    /**
     * 对象存储配置。
     *
     * <p>当前实现使用阿里云 OSS；bucket、ak/sk、region 全部具备时才允许上传。</p>
     */
    public static class Storage {
        private String provider = "aliyun-oss";
        private String region = "";
        private String endpoint = "";
        private String bucket = "";
        private String accessKeyId = "";
        private String accessKeySecret = "";
        private String publicBaseUrl = "";

        public boolean isConfigured() {
            return bucket != null && !bucket.isBlank()
                && accessKeyId != null && !accessKeyId.isBlank()
                && accessKeySecret != null && !accessKeySecret.isBlank()
                && region != null && !region.isBlank();
        }

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public String getRegion() {
            return region;
        }

        public void setRegion(String region) {
            this.region = region;
        }

        public String getEndpoint() {
            return endpoint;
        }

        public void setEndpoint(String endpoint) {
            this.endpoint = endpoint;
        }

        public String getBucket() {
            return bucket;
        }

        public void setBucket(String bucket) {
            this.bucket = bucket;
        }

        public String getAccessKeyId() {
            return accessKeyId;
        }

        public void setAccessKeyId(String accessKeyId) {
            this.accessKeyId = accessKeyId;
        }

        public String getAccessKeySecret() {
            return accessKeySecret;
        }

        public void setAccessKeySecret(String accessKeySecret) {
            this.accessKeySecret = accessKeySecret;
        }

        public String getPublicBaseUrl() {
            return publicBaseUrl;
        }

        public void setPublicBaseUrl(String publicBaseUrl) {
            this.publicBaseUrl = publicBaseUrl;
        }
    }

    /**
     * 各业务场景的限流桶。
     */
    public static class RateLimit {
        private final Bucket authLogin = new Bucket(10, Duration.ofMinutes(1));
        private final Bucket authRegister = new Bucket(5, Duration.ofHours(1));
        private final Bucket authSendCode = new Bucket(5, Duration.ofMinutes(10));
        private final Bucket authRefresh = new Bucket(30, Duration.ofMinutes(1));
        private final Bucket importText = new Bucket(10, Duration.ofHours(1));
        private final Bucket aiExtraction = new Bucket(60, Duration.ofMinutes(1));
        private final Bucket aiEmbedding = new Bucket(120, Duration.ofMinutes(1));

        public Bucket getAuthLogin() {
            return authLogin;
        }

        public Bucket getAuthRegister() {
            return authRegister;
        }

        public Bucket getAuthSendCode() {
            return authSendCode;
        }

        public Bucket getAuthRefresh() {
            return authRefresh;
        }

        public Bucket getImportText() {
            return importText;
        }

        public Bucket getAiExtraction() {
            return aiExtraction;
        }

        public Bucket getAiEmbedding() {
            return aiEmbedding;
        }
    }

    /**
     * token bucket 参数。
     *
     * <p>capacity 表示一个周期内最多允许的请求数，refillPeriod 表示令牌补满周期。</p>
     */
    public static class Bucket {
        private boolean enabled = true;
        private int capacity;
        private Duration refillPeriod;

        public Bucket() {
            this(60, Duration.ofMinutes(1));
        }

        public Bucket(int capacity, Duration refillPeriod) {
            this.capacity = capacity;
            this.refillPeriod = refillPeriod;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getCapacity() {
            return Math.max(1, capacity);
        }

        public void setCapacity(int capacity) {
            this.capacity = capacity;
        }

        public Duration getRefillPeriod() {
            return refillPeriod == null || refillPeriod.isNegative() || refillPeriod.isZero()
                ? Duration.ofMinutes(1)
                : refillPeriod;
        }

        public void setRefillPeriod(Duration refillPeriod) {
            this.refillPeriod = refillPeriod;
        }
    }

    /**
     * 业务缓存 TTL 配置。
     */
    public static class Cache {
        private Duration importJobTtl = Duration.ofMinutes(30);
        private Duration aiResultTtl = Duration.ofDays(1);
        private Duration topicTreeTtl = Duration.ofHours(1);

        public Duration getImportJobTtl() {
            return nonNullPositive(importJobTtl, Duration.ofMinutes(30));
        }

        public void setImportJobTtl(Duration importJobTtl) {
            this.importJobTtl = importJobTtl;
        }

        public Duration getAiResultTtl() {
            return nonNullPositive(aiResultTtl, Duration.ofDays(1));
        }

        public void setAiResultTtl(Duration aiResultTtl) {
            this.aiResultTtl = aiResultTtl;
        }

        public Duration getTopicTreeTtl() {
            return nonNullPositive(topicTreeTtl, Duration.ofHours(1));
        }

        public void setTopicTreeTtl(Duration topicTreeTtl) {
            this.topicTreeTtl = topicTreeTtl;
        }

        private Duration nonNullPositive(Duration value, Duration fallback) {
            return value == null || value.isNegative() || value.isZero() ? fallback : value;
        }
    }
}
