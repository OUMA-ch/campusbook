CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE users
    ADD COLUMN password_hash VARCHAR(100) NOT NULL,
    ADD COLUMN role VARCHAR(20) NOT NULL,
    ADD CONSTRAINT users_role_valid
        CHECK (role IN ('ADMIN', 'PROF', 'ETUDIANT'));

ALTER TABLE rooms
    ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE bookings
    ADD COLUMN purpose VARCHAR(255) NOT NULL,
    ADD COLUMN status VARCHAR(20) NOT NULL,
    ADD COLUMN decided_by BIGINT REFERENCES users (id),
    ADD COLUMN rejection_reason VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT now(),
    ADD CONSTRAINT bookings_status_valid
        CHECK (status IN ('EN_ATTENTE', 'CONFIRMEE', 'REFUSEE', 'ANNULEE')),
    ADD CONSTRAINT bookings_no_overlap
        EXCLUDE USING gist (
            room_id WITH =,
            tsrange(start_time, end_time) WITH &&
        ) WHERE (status IN ('EN_ATTENTE', 'CONFIRMEE'));

CREATE INDEX bookings_user_idx ON bookings (user_id, start_time);

CREATE TABLE equipments (
                            id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                            name VARCHAR(100) NOT NULL UNIQUE
);

CREATE TABLE room_equipments (
                                 room_id      BIGINT NOT NULL REFERENCES rooms (id),
                                 equipment_id BIGINT NOT NULL REFERENCES equipments (id),
                                 PRIMARY KEY (room_id, equipment_id)
);

CREATE TABLE notifications (
                               id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                               user_id    BIGINT NOT NULL REFERENCES users (id),
                               booking_id BIGINT NOT NULL REFERENCES bookings (id),
                               message    VARCHAR(255) NOT NULL,
                               read       BOOLEAN NOT NULL DEFAULT FALSE,
                               created_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX notifications_user_idx ON notifications (user_id, read);