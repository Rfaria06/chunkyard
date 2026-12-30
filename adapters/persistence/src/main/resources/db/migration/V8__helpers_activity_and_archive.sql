-- Whether somebody was in the admin group when they were here the last time. Until then, nobody knows.
alter table account
    add column admin boolean not null default false;

-- Who looks after which servers without being an admin.
create table helper (
    account_id uuid not null references account on delete cascade,
    server_id  uuid not null references server on delete cascade,
    primary key (account_id, server_id)
);

-- A server in the archive only has its backups left. Another one can get its port meanwhile.
alter table server
    add column archived_at timestamptz,
    add column archived_by text;
alter table server
    drop constraint server_port_key;
create unique index server_port on server (port) where archived_at is null;

-- Whether a server may also get versions of Minecraft or of its software that are not finished yet.
alter table server
    add column daring boolean not null default false;

-- What people and Chunkyard did. It outlives the servers it is about, so it only holds their names.
create table activity (
    id          uuid primary key,
    at          timestamptz not null,
    what        text        not null,
    by          text,
    server_id   uuid,
    server_name text,
    about       text        not null,
    before      text        not null,
    after       text        not null,
    target      uuid
);

create index activity_at on activity (at);
create index activity_server on activity (server_id, at);

-- What is known about the time before there was such a list.
insert into activity (id, at, what, by, server_id, server_name, about, before, after)
select change.id, change.changed_at, 'SETTING_CHANGED', change.changed_by, server.id, server.name, change.setting,
       change.before, change.after
from setting_change change
         join server on server.id = change.server_id;

insert into activity (id, at, what, by, server_id, server_name, about, before, after)
select job.id, job.ended_at, 'BACKED_UP', job.started_by, server.id, server.name, '', '', ''
from job
         join server on server.id = job.server_id
where job.kind = 'BACK_UP'
  and job.outcome = 'DONE';

insert into activity (id, at, what, by, server_id, server_name, about, before, after)
select gen_random_uuid(), server.licence_accepted_at, 'SERVER_CREATED', account.name, server.id, server.name, '', '', ''
from server
         join account on account.id = server.created_by;
