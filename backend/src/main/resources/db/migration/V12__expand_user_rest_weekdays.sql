ALTER TABLE users
    ADD COLUMN rest_weekdays VARCHAR(40);

UPDATE users
   SET rest_weekdays = rest_weekday
 WHERE rest_weekday IS NOT NULL;

ALTER TABLE users
    DROP CONSTRAINT ck_users_rest_weekday;

ALTER TABLE users
    DROP COLUMN rest_weekday;
