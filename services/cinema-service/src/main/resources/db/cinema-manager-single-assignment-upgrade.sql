-- Review existing assignments before applying. Resolve duplicate user_id rows first.
CREATE UNIQUE INDEX uq_cinema_managers_user_id ON cinema_managers (user_id);
