-- 过关 Preflight 建表脚本
-- MySQL 8.0 / utf8mb4 / InnoDB
-- 执行：mysql -u root -p < schema.sql

CREATE DATABASE IF NOT EXISTS preflight
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_general_ci;

USE preflight;

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS pf_check_stat;
DROP TABLE IF EXISTS pf_check_result;
DROP TABLE IF EXISTS pf_check_run;
DROP TABLE IF EXISTS pf_submission;
DROP TABLE IF EXISTS pf_spec;
DROP TABLE IF EXISTS pf_assignment;
DROP TABLE IF EXISTS pf_course_member;
DROP TABLE IF EXISTS pf_course;
DROP TABLE IF EXISTS pf_user;
SET FOREIGN_KEY_CHECKS = 1;

-- 1. 用户
CREATE TABLE pf_user (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  email         VARCHAR(120) NOT NULL,
  password_hash VARCHAR(72) NOT NULL COMMENT 'BCrypt',
  name          VARCHAR(40)  NOT NULL,
  role          ENUM('STUDENT','TEACHER','ADMIN') NOT NULL DEFAULT 'STUDENT',
  student_no    VARCHAR(32)  NULL COMMENT '学号，学生必填',
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_email (email),
  UNIQUE KEY uk_student_no (student_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户';

-- 2. 课程
CREATE TABLE pf_course (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  teacher_id  BIGINT NOT NULL,
  name        VARCHAR(80) NOT NULL,
  term        VARCHAR(20) NOT NULL COMMENT '如 2026-2027-1',
  description VARCHAR(500) NULL,
  code        CHAR(6) NOT NULL COMMENT '6位大写课程码，去易混字符 O/0/I/1',
  archived    TINYINT(1) NOT NULL DEFAULT 0,
  created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_code (code),
  KEY idx_teacher (teacher_id),
  CONSTRAINT fk_course_teacher FOREIGN KEY (teacher_id) REFERENCES pf_user(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程';

-- 3. 课程成员
CREATE TABLE pf_course_member (
  id         BIGINT PRIMARY KEY AUTO_INCREMENT,
  course_id  BIGINT NOT NULL,
  user_id    BIGINT NOT NULL,
  joined_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_course_user (course_id, user_id),
  KEY idx_user (user_id),
  CONSTRAINT fk_member_course FOREIGN KEY (course_id) REFERENCES pf_course(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程成员';

-- 4. 作业
CREATE TABLE pf_assignment (
  id              BIGINT PRIMARY KEY AUTO_INCREMENT,
  course_id       BIGINT NOT NULL,
  title           VARCHAR(120) NOT NULL,
  description     VARCHAR(2000) NULL,
  due_at          DATETIME NULL,
  allow_late      TINYINT(1) NOT NULL DEFAULT 1,
  max_size_mb     INT NOT NULL DEFAULT 20,
  current_spec_id BIGINT NULL COMMENT '当前生效清单',
  created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_course (course_id, created_at DESC),
  CONSTRAINT fk_assign_course FOREIGN KEY (course_id) REFERENCES pf_course(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='作业';

-- 5. 清单版本
CREATE TABLE pf_spec (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  assignment_id BIGINT NOT NULL,
  version       INT NOT NULL,
  yaml_content  MEDIUMTEXT NOT NULL,
  parsed_json   MEDIUMTEXT NULL COMMENT '解析后的检查项 JSON，执行时直接读',
  check_count   INT NOT NULL DEFAULT 0,
  published_by  BIGINT NOT NULL,
  published_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_assign_version (assignment_id, version),
  CONSTRAINT fk_spec_assign FOREIGN KEY (assignment_id) REFERENCES pf_assignment(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='验收清单版本';

-- 6. 提交
CREATE TABLE pf_submission (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  assignment_id BIGINT NOT NULL,
  student_id    BIGINT NOT NULL,
  spec_id       BIGINT NOT NULL COMMENT '提交时生效的清单版本',
  file_path     VARCHAR(300) NOT NULL,
  file_size     BIGINT NOT NULL,
  file_sha256   CHAR(64) NOT NULL,
  status        ENUM('QUEUED','RUNNING','DONE','FAILED') NOT NULL DEFAULT 'QUEUED',
  score         DECIMAL(5,1) NULL,
  passed_count  INT NOT NULL DEFAULT 0,
  error_total   INT NOT NULL DEFAULT 0,
  error_message VARCHAR(500) NULL,
  submitted_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  started_at    DATETIME NULL,
  finished_at   DATETIME NULL,
  KEY idx_assign_student (assignment_id, student_id, submitted_at DESC),
  KEY idx_status (status),
  CONSTRAINT fk_sub_assign  FOREIGN KEY (assignment_id) REFERENCES pf_assignment(id),
  CONSTRAINT fk_sub_student FOREIGN KEY (student_id)    REFERENCES pf_user(id),
  CONSTRAINT fk_sub_spec    FOREIGN KEY (spec_id)       REFERENCES pf_spec(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提交';

-- 7. 检查运行
CREATE TABLE pf_check_run (
  id              BIGINT PRIMARY KEY AUTO_INCREMENT,
  submission_id   BIGINT NOT NULL,
  spec_id         BIGINT NOT NULL,
  status          ENUM('QUEUED','RUNNING','DONE','FAILED') NOT NULL DEFAULT 'QUEUED',
  total_checks    INT NOT NULL DEFAULT 0,
  finished_checks INT NOT NULL DEFAULT 0,
  current_check   VARCHAR(60) NULL COMMENT '当前执行中的检查名',
  started_at      DATETIME NULL,
  finished_at     DATETIME NULL,
  UNIQUE KEY uk_submission (submission_id),
  CONSTRAINT fk_run_sub FOREIGN KEY (submission_id) REFERENCES pf_submission(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='一次检查运行';

-- 8. 单条检查结果
CREATE TABLE pf_check_result (
  id             BIGINT PRIMARY KEY AUTO_INCREMENT,
  run_id         BIGINT NOT NULL,
  check_key      VARCHAR(50) NOT NULL,
  check_name     VARCHAR(60) NOT NULL,
  check_type     VARCHAR(20) NOT NULL,
  severity       ENUM('error','warn','info') NOT NULL DEFAULT 'error',
  status         ENUM('pass','fail','warn','skipped') NOT NULL,
  duration_ms    INT NOT NULL DEFAULT 0,
  output_summary VARCHAR(2000) NULL COMMENT '截断后的原始输出',
  hint           VARCHAR(500) NULL,
  sort_order     INT NOT NULL DEFAULT 0,
  created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_run (run_id, sort_order),
  KEY idx_key (check_key),
  CONSTRAINT fk_result_run FOREIGN KEY (run_id) REFERENCES pf_check_run(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='检查结果';

-- 9. 检查项聚合统计（教师端分布图数据源）
CREATE TABLE pf_check_stat (
  id               BIGINT PRIMARY KEY AUTO_INCREMENT,
  assignment_id    BIGINT NOT NULL,
  check_key        VARCHAR(50) NOT NULL,
  check_name       VARCHAR(60) NOT NULL,
  pass_count       INT NOT NULL DEFAULT 0,
  fail_count       INT NOT NULL DEFAULT 0,
  warn_count       INT NOT NULL DEFAULT 0,
  skip_count       INT NOT NULL DEFAULT 0,
  total_duration_ms BIGINT NOT NULL DEFAULT 0,
  last_computed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_assign_key (assignment_id, check_key),
  CONSTRAINT fk_stat_assign FOREIGN KEY (assignment_id) REFERENCES pf_assignment(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='检查项聚合统计';
