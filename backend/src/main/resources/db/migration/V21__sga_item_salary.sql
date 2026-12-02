-- 판관비 항목에 비개발자 급여 추가 (2026-11-27 회의 수정 7번: 비개발자 비용 등록 구분)
-- 임원·경영지원 등 프로젝트에 투입되지 않는 인원의 급여를 재무항목 판관비로 등록할 때 쓴다.
-- 개발자 인건비는 인력 급여로 매출원가(배분·대기 원가)에 이미 잡히므로 여기에 넣지 않는다(이중 계산 방지).
INSERT INTO TB_SY_CODE (CODE_GRP_ID, CODE, CODE_NM, SORT_ORD, USE_YN, DEL_YN, CODE_VAL, UNIT_NM, ADD_VAL1, ADD_VAL2, REG_USER_ID)
SELECT 'SGA_ITEM', 'SALARY', '급여(비개발자)', COALESCE(MAX(SORT_ORD), 0) + 1, 'Y', 'N', NULL, NULL, NULL, NULL, 'SYSTEM'
FROM TB_SY_CODE WHERE CODE_GRP_ID = 'SGA_ITEM';
