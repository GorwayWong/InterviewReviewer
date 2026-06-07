create table app_user (
    id uuid primary key,
    email varchar(255) not null unique,
    password_hash varchar(255) not null,
    nickname varchar(255) not null,
    status varchar(32) not null,
    created_at timestamp with time zone not null
);

create table refresh_token_session (
    id uuid primary key,
    user_id uuid not null,
    family_id uuid not null,
    token_hash varchar(128) not null unique,
    expires_at timestamp with time zone not null,
    revoked_at timestamp with time zone,
    rotated_from_id uuid,
    user_agent varchar(512),
    ip varchar(128),
    created_at timestamp with time zone not null
);
create index idx_refresh_token_user on refresh_token_session(user_id);

create table topic (
    id uuid primary key,
    parent_id uuid,
    name varchar(255) not null,
    slug varchar(255) not null unique,
    path varchar(255) not null,
    sort_order integer not null
);

create table source_document (
    id uuid primary key,
    user_id uuid not null,
    title varchar(255) not null,
    source_type varchar(64) not null,
    raw_markdown text not null,
    sha256 varchar(128) not null,
    import_status varchar(32) not null,
    created_at timestamp with time zone not null
);
create index idx_source_document_user on source_document(user_id);

create table source_asset (
    id uuid primary key,
    document_id uuid,
    user_id uuid not null,
    object_key varchar(512) not null,
    public_url varchar(1024) not null,
    mime_type varchar(128) not null,
    size_bytes bigint not null,
    checksum varchar(128),
    created_at timestamp with time zone not null
);
create index idx_source_asset_user on source_asset(user_id);

create table source_segment (
    id uuid primary key,
    document_id uuid not null,
    segment_index integer not null,
    heading_path varchar(512),
    raw_md text not null,
    plain_text text not null,
    image_refs_json varchar(2048),
    formula_refs_json varchar(2048),
    llm_status varchar(64) not null,
    exact_hash varchar(128) not null
);
create index idx_source_segment_document on source_segment(document_id);

create table question (
    id uuid primary key,
    canonical_key varchar(128) not null unique,
    stem_md text not null,
    answer_md text,
    ai_explanation_md text,
    occurrence_count integer not null,
    difficulty_label varchar(64),
    status varchar(32) not null,
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null
);

create table question_topic (
    id uuid primary key,
    question_id uuid not null,
    topic_id uuid not null,
    confidence double precision not null,
    is_primary boolean not null,
    constraint uq_question_topic unique(question_id, topic_id)
);
create index idx_question_topic_topic on question_topic(topic_id);

create table question_embedding (
    id uuid primary key,
    question_id uuid not null unique,
    provider varchar(128) not null,
    model varchar(128) not null,
    dimension integer,
    embedding_json text not null,
    created_at timestamp with time zone not null
);

create table review_card (
    id uuid primary key,
    user_id uuid not null,
    question_id uuid not null,
    memory_state varchar(32) not null,
    stability double precision not null,
    difficulty double precision not null,
    due_at timestamp with time zone not null,
    last_review_at timestamp with time zone,
    review_count integer not null,
    lapse_count integer not null,
    created_at timestamp with time zone not null,
    constraint uq_review_card_user_question unique(user_id, question_id)
);
create index idx_review_card_user_due on review_card(user_id, due_at);

create table review_log (
    id uuid primary key,
    review_card_id uuid not null,
    grade varchar(32) not null,
    reviewed_at timestamp with time zone not null,
    response_ms bigint,
    scheduler_snapshot_json varchar(1024)
);
create index idx_review_log_card on review_log(review_card_id);

create table import_job (
    id uuid primary key,
    user_id uuid not null,
    document_id uuid not null,
    status varchar(32) not null,
    progress integer not null,
    total_segments integer not null,
    processed_segments integer not null,
    error_message varchar(1024),
    warning varchar(512),
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null
);
create index idx_import_job_user on import_job(user_id);

create table ai_call_log (
    id uuid primary key,
    provider varchar(128) not null,
    model varchar(128) not null,
    task varchar(128) not null,
    request_hash varchar(128) not null,
    response_status varchar(64) not null,
    error_message varchar(512),
    created_at timestamp with time zone not null
);
