create table events (
    id        bigserial primary key,
    name      text   not null,
    capacity  int    not null check (capacity > 0),
    available int    not null,
    version   bigint not null default 0
);

create table bookings (
    id          bigserial primary key,
    event_id    bigint      not null references events (id),
    seat_number int         not null,
    status      varchar(20) not null,
    strategy    varchar(20) not null,
    created_at  timestamptz not null default now()
);

create index idx_bookings_event_seat on bookings (event_id, seat_number);

insert into events (name, capacity, available) values ('FlashDrop Live', 50, 50);
