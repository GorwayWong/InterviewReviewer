package com.gorway.interreview.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private final Jwt jwt = new Jwt();
    private final Ai ai = new Ai();
    private final Storage storage = new Storage();
    private final RateLimit rateLimit = new RateLimit();
    private final Cache cache = new Cache();

    public Jwt getJwt() {
        return jwt;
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

    public static class RateLimit {
        private final Bucket authLogin = new Bucket(10, Duration.ofMinutes(1));
        private final Bucket authRegister = new Bucket(5, Duration.ofHours(1));
        private final Bucket importText = new Bucket(10, Duration.ofHours(1));
        private final Bucket aiExtraction = new Bucket(60, Duration.ofMinutes(1));
        private final Bucket aiEmbedding = new Bucket(120, Duration.ofMinutes(1));

        public Bucket getAuthLogin() {
            return authLogin;
        }

        public Bucket getAuthRegister() {
            return authRegister;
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
