-- The browser only holds the session id. Its hash is stored here, so a copy of this table opens no session,
-- and the tokens arrive already encrypted with a key made from the OIDC client secret.
create table login_session (
    id_hash                 bytea primary key,
    id_token                text        not null,
    access_token            text,
    access_token_expires_in bigint,
    access_token_scope      text,
    refresh_token           text,
    expires_at              timestamptz not null
);

create index login_session_expires_at on login_session (expires_at);
