-- Sportmedics Gestión - Esquema inicial (MySQL 8.4)
-- Reglas clave:
--   * Identificadores BIGINT, montos DECIMAL(12,2), fechas de vigencia DATE, eventos DATETIME(6).
--   * Sin cascadas de borrado sobre datos financieros, alumnos ni auditoría (ON DELETE RESTRICT).
--   * Invariantes financieros garantizados con CHECK constraints en motor.

CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(50) NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT chk_users_role CHECK (role IN ('OWNER', 'TRAINER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE students (
    id BIGINT NOT NULL AUTO_INCREMENT,
    first_name VARCHAR(80) NOT NULL,
    last_name VARCHAR(80) NOT NULL,
    phone VARCHAR(30) NOT NULL,
    email VARCHAR(150) NULL,
    registration_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    notes TEXT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_students_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'SUSPENDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_students_status ON students (status);
CREATE INDEX idx_students_name ON students (last_name, first_name);
CREATE INDEX idx_students_phone ON students (phone);

CREATE TABLE membership_plans (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    duration_days INT NOT NULL,
    price DECIMAL(12,2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_membership_plans_name UNIQUE (name),
    CONSTRAINT chk_membership_plans_duration CHECK (duration_days > 0),
    CONSTRAINT chk_membership_plans_price CHECK (price > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE memberships (
    id BIGINT NOT NULL AUTO_INCREMENT,
    student_id BIGINT NOT NULL,
    plan_id BIGINT NOT NULL,
    plan_name_snapshot VARCHAR(100) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    duration_days INT NOT NULL,
    price DECIMAL(12,2) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_by BIGINT NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_memberships_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE RESTRICT,
    CONSTRAINT fk_memberships_plan FOREIGN KEY (plan_id) REFERENCES membership_plans (id) ON DELETE RESTRICT,
    CONSTRAINT fk_memberships_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_memberships_dates CHECK (end_date >= start_date),
    CONSTRAINT chk_memberships_duration CHECK (duration_days > 0),
    CONSTRAINT chk_memberships_price CHECK (price > 0),
    CONSTRAINT chk_memberships_status CHECK (status IN ('ACTIVE', 'EXPIRED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_memberships_student_status ON memberships (student_id, status);
CREATE INDEX idx_memberships_end_date ON memberships (end_date);
CREATE INDEX idx_memberships_dates ON memberships (start_date, end_date);

CREATE TABLE daily_pass_plans (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    price DECIMAL(12,2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_daily_pass_plans_name UNIQUE (name),
    CONSTRAINT chk_daily_pass_plans_price CHECK (price > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE payments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    student_id BIGINT NULL,
    membership_id BIGINT NULL,
    daily_pass_plan_id BIGINT NULL,
    registered_by BIGINT NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    type VARCHAR(20) NOT NULL,
    method VARCHAR(20) NOT NULL,
    valid_on DATE NULL,
    paid_at DATETIME(6) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'VALID',
    description VARCHAR(255) NULL,
    voided_at DATETIME(6) NULL,
    voided_by BIGINT NULL,
    void_reason VARCHAR(255) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_payments_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE RESTRICT,
    CONSTRAINT fk_payments_membership FOREIGN KEY (membership_id) REFERENCES memberships (id) ON DELETE RESTRICT,
    CONSTRAINT fk_payments_daily_pass_plan FOREIGN KEY (daily_pass_plan_id) REFERENCES daily_pass_plans (id) ON DELETE RESTRICT,
    CONSTRAINT fk_payments_registered_by FOREIGN KEY (registered_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_payments_voided_by FOREIGN KEY (voided_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_payments_amount CHECK (amount > 0),
    CONSTRAINT chk_payments_type CHECK (type IN ('MEMBERSHIP', 'DAILY_PASS')),
    CONSTRAINT chk_payments_method CHECK (method IN ('CASH', 'BANK_TRANSFER', 'CARD', 'OTHER')),
    CONSTRAINT chk_payments_status CHECK (status IN ('VALID', 'VOIDED')),
    CONSTRAINT chk_payments_type_consistency CHECK (
        (type = 'MEMBERSHIP' AND membership_id IS NOT NULL AND daily_pass_plan_id IS NULL AND student_id IS NOT NULL AND valid_on IS NULL)
        OR
        (type = 'DAILY_PASS' AND daily_pass_plan_id IS NOT NULL AND membership_id IS NULL AND valid_on IS NOT NULL)
    ),
    CONSTRAINT chk_payments_void_consistency CHECK (
        (status = 'VALID' AND voided_at IS NULL AND voided_by IS NULL AND void_reason IS NULL)
        OR
        (status = 'VOIDED' AND voided_at IS NOT NULL AND voided_by IS NOT NULL AND void_reason IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_payments_membership_status ON payments (membership_id, status);
CREATE INDEX idx_payments_status_paid_at_type ON payments (status, paid_at, type);
CREATE INDEX idx_payments_student_paid_at ON payments (student_id, paid_at);
CREATE INDEX idx_payments_valid_on ON payments (valid_on);

CREATE TABLE expenses (
    id BIGINT NOT NULL AUTO_INCREMENT,
    registered_by BIGINT NOT NULL,
    description VARCHAR(255) NOT NULL,
    category VARCHAR(30) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    expense_date DATE NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_expenses_registered_by FOREIGN KEY (registered_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_expenses_category CHECK (category IN ('RENT', 'UTILITIES', 'EQUIPMENT', 'MAINTENANCE', 'SALARIES', 'OTHER')),
    CONSTRAINT chk_expenses_amount CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_expenses_date_category ON expenses (expense_date, category);

CREATE TABLE attendances (
    id BIGINT NOT NULL AUTO_INCREMENT,
    student_id BIGINT NOT NULL,
    registered_by BIGINT NOT NULL,
    attended_at DATETIME(6) NOT NULL,
    notes VARCHAR(255) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_attendances_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE RESTRICT,
    CONSTRAINT fk_attendances_registered_by FOREIGN KEY (registered_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_attendances_student_date ON attendances (student_id, attended_at);
CREATE INDEX idx_attendances_attended_at ON attendances (attended_at);

CREATE TABLE audit_logs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NULL,
    action VARCHAR(50) NOT NULL,
    entity_name VARCHAR(50) NOT NULL,
    entity_id BIGINT NOT NULL,
    details JSON NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_audit_logs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_audit_entity ON audit_logs (entity_name, entity_id);
CREATE INDEX idx_audit_created_at ON audit_logs (created_at);
CREATE INDEX idx_audit_user ON audit_logs (user_id);
