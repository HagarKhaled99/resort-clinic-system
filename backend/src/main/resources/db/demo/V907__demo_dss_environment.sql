-- Synthetic demo data only: marks this database as the DEMO environment. With DSS_DEMO_MODE=true the DSS then shows
-- PENDING rules, labelled "Demo – pending physician approval". A real database never runs this file
-- (FLYWAY_LOCATIONS=classpath:db/migration), so there unapproved rules stay silent whatever DSS_DEMO_MODE says.
INSERT INTO dss_environment (setting, val) VALUES ('DEMO_DATA', 'true');
