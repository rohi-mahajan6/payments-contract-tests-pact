-- optional free-text note from the caller; existing rows keep NULL
ALTER TABLE payments ADD COLUMN note VARCHAR(255);
