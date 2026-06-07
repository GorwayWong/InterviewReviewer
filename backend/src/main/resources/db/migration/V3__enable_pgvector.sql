create extension if not exists vector;

alter table question_embedding
    add column if not exists embedding vector(1024);

create index if not exists idx_question_embedding_vector_hnsw
    on question_embedding using hnsw (embedding vector_cosine_ops);
