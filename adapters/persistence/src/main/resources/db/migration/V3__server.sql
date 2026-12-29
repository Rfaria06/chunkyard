create table server (
    id                  uuid primary key,
    name                text        not null,
    world               text        not null,
    version             text        not null,
    java                integer     not null,
    memory              integer     not null,
    port                integer     not null unique,
    join_key            text        not null unique,
    wanted              boolean     not null,
    created_by          uuid        not null references account,
    -- Creating a server includes accepting Minecraft's licence terms, so created_by is also who accepted them.
    licence_accepted_at timestamptz not null
);
