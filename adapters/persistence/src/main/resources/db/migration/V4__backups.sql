alter table server
    add column last_played timestamptz;

-- Long work such as a backup. The backups themselves are not in here but in the storage, together with their list.
create table job (
    id          uuid primary key,
    kind        text        not null,
    server_id   uuid references server on delete cascade,
    target      uuid,
    started_by  text,
    started_at  timestamptz not null,
    -- Null until it has ended, like everything below. After a restart, Chunkyard does an unfinished job again.
    ended_at    timestamptz,
    outcome     text,
    problem     text,
    backups     integer,
    damaged     integer,
    bytes       bigint,
    new_bytes   bigint
);

create index job_started_at on job (started_at);

-- What people changed about Chunkyard itself.
create table setting (
    name  text primary key,
    value text not null
);
