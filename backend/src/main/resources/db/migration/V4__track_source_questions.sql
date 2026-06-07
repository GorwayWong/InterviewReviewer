create table source_question (
    id uuid primary key,
    document_id uuid not null,
    question_id uuid not null,
    created_at timestamp with time zone not null
);

create unique index uq_source_question_document_question
    on source_question(document_id, question_id);

create index idx_source_question_document
    on source_question(document_id);

create index idx_source_question_question
    on source_question(question_id);

create index idx_import_job_document
    on import_job(document_id);
