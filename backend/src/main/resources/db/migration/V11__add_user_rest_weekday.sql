ALTER TABLE users
    ADD COLUMN rest_weekday VARCHAR(15);

ALTER TABLE users
    ADD CONSTRAINT ck_users_rest_weekday
        CHECK (
            rest_weekday IS NULL
            OR rest_weekday IN (
                'MONDAY',
                'TUESDAY',
                'WEDNESDAY',
                'THURSDAY',
                'FRIDAY',
                'SATURDAY',
                'SUNDAY'
            )
        );
