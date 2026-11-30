ALTER TABLE tb_hr_cand ADD COLUMN worked_with_company boolean NOT NULL DEFAULT false;
COMMENT ON COLUMN tb_hr_cand.worked_with_company IS '우리 회사와 협업한 이력이 있는 외부 인력 후보';

CREATE TABLE tb_hr_cand_proj (
    cand_id varchar(20) NOT NULL REFERENCES tb_hr_cand(cand_id),
    proj_id varchar(20) NOT NULL REFERENCES tb_pj_proj(proj_id),
    PRIMARY KEY (cand_id, proj_id)
);
CREATE INDEX ix_tb_hr_cand_proj_project ON tb_hr_cand_proj(proj_id);

CREATE TABLE tb_hr_dev_experience (
    dev_id varchar(20) NOT NULL REFERENCES tb_hr_dev(dev_id),
    sort_ord integer NOT NULL,
    proj_nm varchar(100) NOT NULL,
    bgn_dt date,
    end_dt date,
    role_nm varchar(50),
    memo_cn varchar(300),
    PRIMARY KEY (dev_id, sort_ord),
    CHECK (end_dt IS NULL OR bgn_dt IS NULL OR bgn_dt <= end_dt)
);
COMMENT ON TABLE tb_hr_dev_experience IS '개발자 상세에서 직접 관리하는 사외 프로젝트 경험';
