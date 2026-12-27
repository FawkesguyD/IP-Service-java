# IP Service Java

IP Service — HTTP-сервис для расчёта сетей IPv4 и IPv6. Все вычисления выполняются локально, без DNS и базы данных.

Стек: Java 21, Maven 3.9, JDK HttpServer, Jackson, JUnit 5.

## Запуск

Выполняйте команды из корневого каталога проекта.

### Docker Compose

Для локального запуска и тестирования сервиса:

```bash
docker compose up -d
```

Проверка API (требуются Bash, curl и jq):

```bash
bash scripts/check-api.sh
```

Остановка сервиса:

```bash
docker compose down
```

### Docker

Сборка и запуск локального образа:

```bash
docker build -t ip-service-java:local .
docker run --rm -p 127.0.0.1:8000:8000 ip-service-java:local
```

### Maven

Требуются JDK 21 и Maven 3.9.

```bash
mvn clean verify
java -jar target/ip-service.jar
```

### GitHub Container Registry

Для запуска опубликованного образа используйте коммит с успешно завершённым CI/CD:

```bash
IMAGE="ghcr.io/fawkesguyd/ip-service-java:sha-$(git rev-parse HEAD)"
docker pull "$IMAGE"
docker run --rm -p 127.0.0.1:8000:8000 "$IMAGE"
```

Для приватного пакета выполните `docker login ghcr.io -u USERNAME` с токеном, имеющим право `read:packages`.

Образы публикуются для `linux/amd64`. На ARM64 при необходимости укажите `--platform linux/amd64` в командах Docker.

## API

Базовый адрес: `http://127.0.0.1:8000`. Все запросы используют метод GET.

| Путь | Параметры | Описание |
| --- | --- | --- |
| `/health` | — | Проверка состояния сервиса |
| `/network` | `cidr` | Расчёт параметров сети |
| `/subnets` | `cidr`, `prefix` | Разделение сети на подсети (до 1024) |
| `/contains` | `cidr`, `ip` | Проверка принадлежности IP-адреса сети |
| `/overlap` | `a`, `b` | Проверка пересечения сетей |
| `/validate` | `ip` | Проверка и классификация IP-адреса |
| `/summarize` | `cidr` (1–128 значений) | Агрегация сетей |
| `/metrics` | — | Метрики Prometheus |

Примеры запросов:

```bash
curl -fsS http://127.0.0.1:8000/health
curl -fsS 'http://127.0.0.1:8000/network?cidr=192.168.1.15/24'
curl -fsS 'http://127.0.0.1:8000/network?cidr=2001:db8::1/64'
```

Некорректные параметры возвращают HTTP 422 с полем `detail`. Для неверного IP-адреса в `/validate` возвращается HTTP 200 и `{"valid":false}`.

Для работы с количеством адресов IPv6 используйте клиент с поддержкой больших целых чисел.

Документация: [API](http://127.0.0.1:8000/docs) · [OpenAPI](http://127.0.0.1:8000/openapi.json).

Метрика Prometheus: `ip_requests_total{route,status}`.

## Тестирование

Запуск тестов JUnit:

```bash
mvn test
```

Запуск проверок HTTP API при работающем сервисе:

```bash
bash scripts/check-api.sh
```

## CI/CD

[GitHub Actions](https://github.com/FawkesguyD/IP-Service-java/actions/workflows/ci-cd.yml) запускает процесс CI/CD при отправке изменений в ветку `main`. Процесс также можно запустить вручную.

| Задание | Зависит от | Описание |
| --- | --- | --- |
| `lint` | Нет | Проверяет исходный код Java с помощью Checkstyle. |
| `test` | `lint` | Запускает тесты JUnit через Maven. |
| `build` | `test` | Собирает Docker-образ без повторного запуска тестов. Сохраняет `image.tar` как артефакт `docker-image`. |
| `publish` | `build` | Загружает образ из артефакта `docker-image`. Публикует образ в GHCR. |
| `verify` | `build`, `publish` | Загружает образ из GHCR и запускает контейнер. Проверяет HTTP API скриптом `scripts/check-api.sh`. |

Тег образа: `sha-<полный SHA коммита>`.

Задания `publish` и `verify` используют секрет `CONTAINER_REGISTRY_TOKEN` для входа в GHCR. Токену нужны права `write:packages` для публикации и `read:packages` для загрузки образа.
