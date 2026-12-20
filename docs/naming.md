# 네이밍

## 클래스

| 대상 | 규칙 | 예 |
|---|---|---|
| 컨트롤러 | `<도메인>Controller` | `MeetingController` |
| 서비스 | `<도메인>Service` | `MeetingService` |
| 리포지토리 | `<엔티티>Repository` | `MeetingMemberRepository` |
| 엔티티 | 테이블명의 PascalCase, 접미사 없음 | `MeetingMember` |
| 요청 DTO | `<도메인><행위>Request` | `MeetingCreateRequest` |
| 응답 DTO | `<도메인><행위>Response` | `MeetingCreateResponse` |
| 설정 | `<대상>Config` | `SwaggerConfig` |
| 스케줄 작업 | `<작업>Job` | `RefreshTokenCleanupJob` |

- **`MeetingDto` 같은 제네릭한 이름을 쓰지 않는다.**
  엔드포인트에 묶지 않으면 필드가 20개까지 늘어나고, 한 화면 때문에 다른 화면의 응답이 바뀐다
- 서비스 인터페이스는 만들지 않는다. 구현체가 1개면 클래스 하나로 충분하다.
  `*Impl` 접미사도 쓰지 않는다

## 메서드

| 상황 | 규칙 |
|---|---|
| 조회 — 결과가 없을 수 있음 | `findXxx` → `Optional<T>` 반환 |
| 조회 — 없으면 예외 | `getXxx` → 없으면 `ApiException` |
| boolean | `isXxx` / `hasXxx` / `existsXxx` |
| 상태 변경 | 도메인 언어로 쓴다. `markArrived()`, `revealPiece()`. `setXxx`는 쓰지 않는다 |

## API 경로

- 경로는 `/api/v1/` 아래에 둔다.
  헬스체크처럼 인프라가 호출하는 엔드포인트만 예외로 밖에 둔다. 현재는 `/health` 하나다
- 컬렉션 세그먼트는 **복수 명사 + 소문자 케밥**, 경로 변수는 camelCase로 쓴다.
  예: `/api/v1/meetings/{meetingId}/members`
- 컬렉션이 아닌 하위 속성이나 행위 세그먼트는 단수 케밥을 허용한다.
  예: `/members/{memberId}/eta`

## 패키지

- 패키지는 **전부 소문자**로 쓰고 언더스코어를 넣지 않는다 (Google Java Style §5.2.1).
  루트 패키지는 `com.dnd.puzzlemeet`이다
- 도메인 코드는 `domain.<도메인>` 아래
  `controller` / `service` / `repository` / `entity` / `dto`로 나눈다
- 이 5개는 최소 집합이고, 닫힌 목록은 아니다.
  필요하면 폴더를 추가한다(예: `exception`, `client`).
  단 `controller`와 `repository` 폴더명은 바꾸지 않는다.
  ArchUnit을 도입하는 PR에서 이 두 문자열로 패키지를 찾는 룰을 만든다
- 스케줄 작업은 `domain.<도메인>.job`에서 `ScheduledJob`을 구현한다. `@Scheduled`는 쓰지 않는다.
  `global.scheduler`의 `JobScheduler`가 빈을 모아 등록하고 `JobExecutor`가 실행과 실패 로그를 맡는다
- 전 도메인 공통 코드는 `global` 아래에 둔다(`response` / `exception` / `config` / `health` 등,
  닫힌 목록 아님)
- **`global` 승격 규칙**: 일반 코드는 도메인 2개 이상이 실제로 import하는 것만 `global`에 둔다.
  1개면 그 도메인 안에 두고, 두 번째 도메인이 쓰는 PR에서 올린다
- 애플리케이션 빈 구성과 외부 연동을 위한 `Config`·`Properties`는 사용 도메인 수와 관계없이
  `global.config`에 둘 수 있다

## DB

- 테이블명은 `snake_case` + **복수**로 쓴다. 엔티티 클래스명은 단수, 테이블명은 복수다.
  예: `User` + `@Table(name = "users")`, `MeetingMember` + `@Table(name = "meeting_members")`
- 컬럼명은 PK는 `id` / FK는 `<참조테이블>_id` / 시각은 `*_at` / boolean은 `is_*`로 쓴다

실제 DDL은 `src/main/resources/db/migration`에 있다.
새 테이블·컬럼을 추가할 때 위 규칙을 지키고, 기존 이름을 확인할 때는 마이그레이션 SQL을 본다
(`docs/entity.md`).

## 테스트

- 테스트 클래스는 `<대상>Test`로 만든다
- **검증 내용은 `@DisplayName`에 한국어 문장 하나로 쓴다.**
  "도착하지 않은 멤버의 퍼즐 조각은 공개되지 않는다"처럼 기대 결과가 문장으로 읽혀야 한다
- 메서드명은 그 문장을 영문으로 짧게 옮긴 것으로 한다
- `기능_상황_기대결과` 같은 별도 규칙은 두지 않는다.
  `@DisplayName`과 같은 정보를 두 번 쓰게 된다
