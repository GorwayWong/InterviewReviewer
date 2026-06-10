alter table review_card
    add column if not exists fsrs_card_json text,
    add column if not exists fsrs_state varchar(32),
    add column if not exists last_rating varchar(32);

create table study_plan (
    id uuid primary key,
    user_id uuid not null,
    topic_id uuid not null,
    duration_days integer not null,
    current_day_number integer not null,
    current_study_date date,
    status varchar(32) not null,
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null,
    archived_at timestamp with time zone
);

create unique index uq_study_plan_user_active
    on study_plan(user_id)
    where status = 'ACTIVE';

create index idx_study_plan_user_status
    on study_plan(user_id, status);

create table study_plan_day (
    id uuid primary key,
    plan_id uuid not null,
    day_number integer not null,
    study_date date not null,
    new_quota integer not null,
    created_at timestamp with time zone not null,
    completed_at timestamp with time zone,
    constraint uq_study_plan_day unique(plan_id, day_number)
);

create index idx_study_plan_day_plan
    on study_plan_day(plan_id, day_number);

create table study_plan_item (
    id uuid primary key,
    plan_id uuid not null,
    plan_day_id uuid not null,
    review_card_id uuid not null,
    item_type varchar(32) not null,
    status varchar(32) not null,
    position integer not null,
    created_at timestamp with time zone not null,
    answered_at timestamp with time zone,
    skipped_at timestamp with time zone,
    constraint uq_study_plan_item_day_card unique(plan_day_id, review_card_id)
);

create index idx_study_plan_item_day_position
    on study_plan_item(plan_day_id, position);

create index idx_study_plan_item_card
    on study_plan_item(review_card_id);
