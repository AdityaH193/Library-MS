-- ===================================================================
--  DEV PROFILE SEED DATA (H2 only)
--
--  Books cannot be created without an existing author and category,
--  and Phase 1 exposes no endpoints for those. This gives the dev
--  profile something to point at while testing /api/books.
--
--  Safe to use plain INSERTs: the dev profile runs create-drop, so the
--  schema is rebuilt empty on every start.
-- ===================================================================

-- Reference data: the three actor types.
INSERT INTO roles (name) VALUES ('ADMIN');
INSERT INTO roles (name) VALUES ('LIBRARIAN');
INSERT INTO roles (name) VALUES ('MEMBER');

INSERT INTO authors (first_name, last_name, biography) VALUES
    ('Robert C.', 'Martin', 'Author of Clean Code; known as Uncle Bob.'),
    ('Joshua', 'Bloch', 'Author of Effective Java; designed the Java Collections Framework.'),
    ('Martin', 'Fowler', 'Author of Refactoring; Chief Scientist at Thoughtworks.');

INSERT INTO categories (name, description) VALUES
    ('Software Engineering', 'Craft, design and maintenance of software.'),
    ('Programming Languages', 'Language-specific texts and references.'),
    ('Fiction', 'Novels and short stories.');

-- -------------------------------------------------------------------
--  Demonstrates the Book / BookCopy split.
--
--  ONE catalogue row for "Clean Code", FOUR physical objects in three
--  different states. The API reports totalCopies = 4 and
--  availableCopies = 2, both COUNTED from these rows rather than stored
--  on the book - so they cannot disagree with reality.
-- -------------------------------------------------------------------
INSERT INTO books (title, isbn, description, publication_year, author_id, category_id) VALUES
    ('Clean Code', '9780132350884', 'A Handbook of Agile Software Craftsmanship.', 2008, 1, 1);

INSERT INTO book_copies (book_id, accession_number, status) VALUES
    (1, 'LIB-2024-0001', 'AVAILABLE'),
    (1, 'LIB-2024-0002', 'BORROWED'),
    (1, 'LIB-2024-0003', 'AVAILABLE'),
    (1, 'LIB-2024-0004', 'DAMAGED');
