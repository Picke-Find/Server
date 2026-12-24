| 경로 | 상태 | 요청당 JDBC 문 |
|---|---|---|
| /api/v1/home | 200 | 3 |
| /api/v1/home (비로그인) | 200 | 0 |
| /api/v1/battles/2/recommendations/interesting | 200 | 5 |
| /api/v1/notifications/unread | 200 | 3 |
| /api/v1/battles/2/recommendations/interesting (캐시 빈 상태 첫 요청) | - | 8 |
