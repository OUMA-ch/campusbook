CREATE TABLE rooms (
                       id       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                       name     VARCHAR(100) NOT NULL UNIQUE,
                       capacity INTEGER NOT NULL,
                       CONSTRAINT rooms_capacity_positive CHECK (capacity > 0)
);

CREATE TABLE users (
                       id    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                       name  VARCHAR(100) NOT NULL,
                       email VARCHAR(255) NOT NULL UNIQUE
);

CREATE TABLE bookings (
                          id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                          room_id    BIGINT NOT NULL REFERENCES rooms (id),
                          user_id    BIGINT NOT NULL REFERENCES users (id),
                          start_time TIMESTAMP NOT NULL,
                          end_time   TIMESTAMP NOT NULL,
                          CONSTRAINT bookings_end_after_start CHECK (end_time > start_time)
);

CREATE INDEX bookings_room_time_idx ON bookings (room_id, start_time);