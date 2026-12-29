-- Until now, every server was the normal game.
alter table server
    add column kind text not null default 'VANILLA';
alter table server
    alter column kind drop default;

-- How many updates a job has found.
alter table job
    add column updates integer;
