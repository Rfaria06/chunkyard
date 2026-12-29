-- How long somebody was playing on a server, all in all. Whoever wants to go back in time sees by this what gets lost.
alter table server
    add column played_millis bigint not null default 0;
