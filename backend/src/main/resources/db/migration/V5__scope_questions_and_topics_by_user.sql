create extension if not exists pgcrypto;

alter table question
    add column if not exists user_id uuid;

alter table topic
    add column if not exists user_id uuid;

alter table question
    drop constraint if exists question_canonical_key_key;

alter table topic
    drop constraint if exists topic_slug_key;

create temporary table tmp_question_owner (
    old_question_id uuid not null,
    user_id uuid not null,
    primary key (old_question_id, user_id)
) on commit drop;

insert into tmp_question_owner (old_question_id, user_id)
select distinct rc.question_id, rc.user_id
from review_card rc
where rc.question_id is not null
  and rc.user_id is not null
on conflict do nothing;

insert into tmp_question_owner (old_question_id, user_id)
select distinct sq.question_id, sd.user_id
from source_question sq
join source_document sd on sd.id = sq.document_id
where sq.question_id is not null
  and sd.user_id is not null
on conflict do nothing;

insert into tmp_question_owner (old_question_id, user_id)
select q.id, first_user.id
from question q
cross join lateral (
    select au.id
    from app_user au
    order by au.created_at, au.id
    limit 1
) first_user
where not exists (
    select 1
    from tmp_question_owner qo
    where qo.old_question_id = q.id
)
on conflict do nothing;

create temporary table tmp_primary_question_owner as
select old_question_id, min(user_id::text)::uuid as user_id
from tmp_question_owner
group by old_question_id;

update question q
set user_id = p.user_id
from tmp_primary_question_owner p
where p.old_question_id = q.id;

create temporary table tmp_question_map as
select
    qo.old_question_id,
    qo.user_id,
    case
        when qo.user_id = p.user_id then qo.old_question_id
        else gen_random_uuid()
    end as new_question_id
from tmp_question_owner qo
join tmp_primary_question_owner p on p.old_question_id = qo.old_question_id;

insert into question (
    id,
    user_id,
    canonical_key,
    stem_md,
    answer_md,
    ai_explanation_md,
    occurrence_count,
    difficulty_label,
    status,
    created_at,
    updated_at
)
select
    qm.new_question_id,
    qm.user_id,
    q.canonical_key,
    q.stem_md,
    q.answer_md,
    q.ai_explanation_md,
    q.occurrence_count,
    q.difficulty_label,
    q.status,
    q.created_at,
    q.updated_at
from tmp_question_map qm
join question q on q.id = qm.old_question_id
where qm.new_question_id <> qm.old_question_id;

insert into question_embedding (
    id,
    question_id,
    provider,
    model,
    dimension,
    embedding_json,
    created_at,
    embedding
)
select
    gen_random_uuid(),
    qm.new_question_id,
    qe.provider,
    qe.model,
    qe.dimension,
    qe.embedding_json,
    qe.created_at,
    qe.embedding
from tmp_question_map qm
join question_embedding qe on qe.question_id = qm.old_question_id
where qm.new_question_id <> qm.old_question_id;

update review_card rc
set question_id = qm.new_question_id
from tmp_question_map qm
where rc.question_id = qm.old_question_id
  and rc.user_id = qm.user_id;

update source_question sq
set question_id = qm.new_question_id
from source_document sd, tmp_question_map qm
where sq.document_id = sd.id
  and sq.question_id = qm.old_question_id
  and sd.user_id = qm.user_id;

create temporary table tmp_topic_owner as
select distinct qt.topic_id as old_topic_id, qm.user_id
from question_topic qt
join tmp_question_map qm on qm.old_question_id = qt.question_id;

create temporary table tmp_primary_topic_owner as
select old_topic_id, min(user_id::text)::uuid as user_id
from tmp_topic_owner
group by old_topic_id;

update topic t
set user_id = p.user_id,
    parent_id = null
from tmp_primary_topic_owner p
where p.old_topic_id = t.id;

create temporary table tmp_topic_map as
select
    topic_owner.old_topic_id,
    topic_owner.user_id,
    case
        when topic_owner.user_id = primary_owner.user_id then topic_owner.old_topic_id
        else gen_random_uuid()
    end as new_topic_id
from tmp_topic_owner topic_owner
join tmp_primary_topic_owner primary_owner on primary_owner.old_topic_id = topic_owner.old_topic_id;

insert into topic (
    id,
    user_id,
    parent_id,
    name,
    slug,
    path,
    sort_order
)
select
    tm.new_topic_id,
    tm.user_id,
    null,
    t.name,
    t.slug,
    t.path,
    t.sort_order
from tmp_topic_map tm
join topic t on t.id = tm.old_topic_id
where tm.new_topic_id <> tm.old_topic_id;

create temporary table tmp_question_topic_rebuild as
select
    gen_random_uuid() as id,
    qm.new_question_id as question_id,
    tm.new_topic_id as topic_id,
    qt.confidence,
    qt.is_primary
from question_topic qt
join tmp_question_map qm on qm.old_question_id = qt.question_id
join tmp_topic_map tm on tm.old_topic_id = qt.topic_id
    and tm.user_id = qm.user_id;

delete from question_topic;

insert into question_topic (
    id,
    question_id,
    topic_id,
    confidence,
    is_primary
)
select
    id,
    question_id,
    topic_id,
    confidence,
    is_primary
from tmp_question_topic_rebuild;

delete from topic t
where not exists (
    select 1
    from tmp_topic_map tm
    where tm.new_topic_id = t.id
);

delete from question_embedding qe
where exists (
    select 1
    from question q
    where q.id = qe.question_id
      and q.user_id is null
);

delete from question q
where q.user_id is null;

alter table question
    alter column user_id set not null;

alter table topic
    alter column user_id set not null;

alter table question
    add constraint uq_question_user_canonical_key unique (user_id, canonical_key);

alter table topic
    add constraint uq_topic_user_slug unique (user_id, slug);

create index if not exists idx_question_user
    on question(user_id);

create index if not exists idx_topic_user_sort
    on topic(user_id, sort_order, name);
