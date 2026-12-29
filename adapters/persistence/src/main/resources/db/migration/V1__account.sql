create table account (
    id         uuid primary key default uuidv7(),
    issuer     text        not null,
    subject    text        not null,
    name       text        not null,
    first_seen timestamptz not null,
    last_seen  timestamptz not null,
    unique (issuer, subject)
);
