-- 청구·입금 엑셀 일괄 등록(B12, UI-13) 양식코드 (2026-11-27 회의)
INSERT INTO TB_SY_CODE (CODE_GRP_ID, CODE, CODE_NM, SORT_ORD, USE_YN, DEL_YN, CODE_VAL, UNIT_NM, ADD_VAL1, ADD_VAL2, REG_USER_ID) VALUES
('FORM_TYPE', 'B12', '청구·입금', 10, 'Y', 'N', NULL, NULL, NULL, NULL, 'SYSTEM');
COMMENT ON COLUMN TB_SY_UPLD.FORM_TYPE_CD IS '양식유형코드: B1 급여 / B2 재무항목 / B5 투입목록 / B6 턴키배분표 / B7 거래처 / B8 개발자 / B9 프로젝트 / B10 사업계획 / B11 전년손익 / B12 청구·입금';
