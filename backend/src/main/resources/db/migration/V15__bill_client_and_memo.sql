-- 청구처·비고 (2026-11-27 회의: 한 프로젝트를 여러 고객사에 나눠 청구, 세금계산서 메모 보관)
-- 두 칸 모두 비워 둘 수 있으며 기존 청구는 바꾸지 않는다. 청구처가 비면 프로젝트 고객사(TB_PJ_PROJ.CUST_CLNT_ID)를 청구처로 본다.
ALTER TABLE TB_BL_BILL ADD COLUMN BILL_CLNT_ID VARCHAR(20);
ALTER TABLE TB_BL_BILL ADD COLUMN BILL_MEMO VARCHAR(500);
ALTER TABLE TB_BL_BILL ADD CONSTRAINT FK_TB_BL_BILL_03 FOREIGN KEY (BILL_CLNT_ID) REFERENCES TB_BS_CLNT (CLNT_ID);
COMMENT ON COLUMN TB_BL_BILL.BILL_CLNT_ID IS '청구처ID: 세금계산서를 받는 고객 거래처. 비면 프로젝트 고객사. 프로젝트 고객사와 같으면 비워 저장. 청구·입금 화면 표시에만 쓰며 프로젝트·집계 기준은 바꾸지 않음(2026-11-27 회의)';
COMMENT ON COLUMN TB_BL_BILL.BILL_MEMO IS '청구비고: PO번호, 발행 메일, 여러 달 합산 사유 등 자유 메모(500자)';
