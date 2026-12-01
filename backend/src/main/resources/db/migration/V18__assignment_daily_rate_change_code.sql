INSERT INTO tb_sy_code(code_grp_id,code,code_nm,sort_ord,use_yn,del_yn,reg_user_id)
SELECT 'ASGN_CHG_TYPE','DUPRC','일 단가 변경',COALESCE(MAX(sort_ord),0)+1,'Y','N','SYSTEM'
FROM tb_sy_code WHERE code_grp_id='ASGN_CHG_TYPE';

COMMENT ON COLUMN tb_pj_asgn_hist.new_uprc IS
'청구 단가. INPUT·UPRC는 월 단가이며 DUPRC는 적용월의 일 단가(빈 값은 자동 계산 복원).';
