-- "Projecteur" and "projecteur" are the same name: the database must reject the second one,
-- even when both requests arrive at the same moment and pass the check in the service.
CREATE UNIQUE INDEX equipments_name_lower_key ON equipments (lower(name));
CREATE UNIQUE INDEX rooms_name_lower_key ON rooms (lower(name));
CREATE UNIQUE INDEX users_email_lower_key ON users (lower(email));
