# 프로젝트 위키

> 상태: 결정 (2026-12-04). 이 디렉터리의 문서 목록과 읽는 순서를 안내합니다.

이 디렉터리는 통합 매출 적재와 당일 첫 매출 알림 과제의 요구사항 해석, 설계, 구현, 측정을 주제별로 나눈 위키입니다. 루트 `README.md`가 프로젝트 소개와 실행 방법, 주요 선택의 요약을 담는다면, 여기서는 각 주제를 자세히 다룹니다. 개발 규칙과 컨벤션은 루트 `CLAUDE.md`에 있습니다.

## 문서 목록

### 과제와 요구사항 해석

| 문서 | 내용 |
|---|---|
| [ASSIGNMENT.md](ASSIGNMENT.md) | 과제 정의서의 요구사항을 절 순서대로 옮기고, 문서 자체의 특이점(Q-01~Q-12)을 모은 정리 |
| [SAMPLE_DATA.md](SAMPLE_DATA.md) | 샘플 14건을 코드로 다시 계산한 분석과, 결정에 따른 기대값 |
| [SPEC_DECISIONS.md](SPEC_DECISIONS.md) | 스펙의 모호한 지점(S-01~S-21)마다 근거, 선택지, 결정 |
| [PRACTITIONER_QUESTIONS.md](PRACTITIONER_QUESTIONS.md) | 현업에게 확인한 질문(H-01~H-27), 답이 없을 때의 가정, 사용자가 정한 항목 |
| [DOMAIN_NOTES.md](DOMAIN_NOTES.md) | 카드·배달앱·네이버 스마트스토어 필드의 도메인 배경 |

### 설계와 구현

| 문서 | 내용 |
|---|---|
| [TECH_STACK.md](TECH_STACK.md) | 기술 스택과 버전 선택 근거, 실행해 확인한 항목 |
| [ARCHITECTURE.md](ARCHITECTURE.md) | 패키지와 의존 방향, 적재·알림·보강의 흐름, JPA와 SQL의 역할, 스레드와 연결 예산 |
| [API.md](API.md) | 적재 API 계약: 요청 형식, 레코드별 결과, 부분 실패, 오류 응답 |
| [MONITORING.md](MONITORING.md) | 지표와 로그, 알림 지연을 재는 방법 |
| [DESIGN_DECISIONS.md](DESIGN_DECISIONS.md) | 설계 쟁점(D-01~D-10)마다 선택지, 결정, 구현 메모 |
| [ERD.md](ERD.md) | 테이블 설계(E-1~E-11), 적재 순서 규칙, 규모 추정 |
| [LOAD_TEST.md](LOAD_TEST.md) | 부하 테스트 조건과 결과, 다시 재는 방법 |

### 제출과 AI 활용

| 문서 | 내용 |
|---|---|
| [SUBMISSION.md](SUBMISSION.md) | 과제 정의서 §6의 제출 요건, 커밋 방침, AI 도구 목록 |
| [AI_REVIEW_LOG.md](AI_REVIEW_LOG.md) | AI가 낸 결과를 고치거나 버린 기록(R-001~) |

## 권장 읽기 순서

- **처음 보는 분**: ASSIGNMENT → ARCHITECTURE → SPEC_DECISIONS → DESIGN_DECISIONS → ERD 순서로 읽으면, 무엇을 요구받았고 무엇을 어떻게 만들었는지가 잡힙니다.
- **코드를 고치는 분**: 루트 `CLAUDE.md`의 개발 가이드와 ARCHITECTURE를 먼저 읽고, ERD 5절(적재 순서 규칙)을 확인하세요. 한 번만 일어나야 하는 처리와 잠금 순서가 여기서 정해집니다.
- **API를 쓰거나 운영하는 분**: API와 MONITORING에 요청·응답 계약과 지표가 있습니다.
- **성능을 보는 분**: LOAD_TEST에 단일 인스턴스의 처리량, 알림 지연, 측정 방법이 있습니다.

항목 ID(S-NN, D-NN, E-N, H-NN, R-NNN)는 문서끼리, 그리고 코드 주석에서 서로 참조하므로 한 번 붙인 번호는 바꾸지 않습니다.
