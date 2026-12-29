-- What stands for a server, now that a server can have several worlds.
alter table server
    rename column world to picture;

-- Everyone who played on a server or was banned there. Who may join and who is banned is in the server's own files.
create table player (
    server_id    uuid not null references server on delete cascade,
    id           uuid not null,
    name         text not null,
    last_seen    timestamptz,
    -- Minecraft only bans for good when it is asked while it runs, so Chunkyard ends the ban itself.
    banned_until timestamptz,
    primary key (server_id, id)
);

create table setting_change (
    id         uuid primary key,
    server_id  uuid        not null references server on delete cascade,
    changed_at timestamptz not null,
    changed_by text        not null,
    setting    text        not null,
    before     text        not null,
    after      text        not null
);

create index setting_change_server on setting_change (server_id, changed_at);
