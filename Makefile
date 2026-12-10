# dev
run-dev:
	docker compose --env-file .envs/.env.dev -f infra/docker-compose.yml -f infra/docker-compose.dev.yml --profile ms up

ci-run-dev:
	docker compose --env-file .envs/.env.dev -f infra/docker-compose.yml -f infra/docker-compose.dev.yml up -d --wait

dev-logs:
	docker compose --env-file .envs/.env.dev -f infra/docker-compose.yml -f infra/docker-compose.dev.yml --profile ms logs

run-dev-down:
	docker compose --env-file .envs/.env.dev -f infra/docker-compose.yml -f infra/docker-compose.dev.yml --profile ms down -v


# test
run-test:
	docker compose --env-file .envs/.env.test -f infra/docker-compose.yml -f infra/docker-compose.test.yml up

ci-run-test:
	docker compose --env-file .envs/.env.test -f infra/docker-compose.yml -f infra/docker-compose.test.yml up -d --wait

test-logs:
	docker compose --env-file .envs/.env.test -f infra/docker-compose.yml -f infra/docker-compose.test.yml logs

run-test-down:
	docker compose --env-file .envs/.env.test -f infra/docker-compose.yml -f infra/docker-compose.test.yml down


# prod
run-prod:
	docker compose --env-file .envs/.env.prod -f infra/docker-compose.yml -f infra/docker-compose.prod.yml up

run-prod-down:
	docker compose --env-file .envs/.env.prod -f infra/docker-compose.yml -f infra/docker-compose.prod.yml down


# build
build-prod:
	docker compose --env-file .envs/.env.prod -f infra/docker-compose.yml -f infra/docker-compose.prod.yml up --build

build-dev:
	docker compose --env-file .envs/.env.dev -f infra/docker-compose.yml -f infra/docker-compose.dev.yml up --build

build-test:
	docker compose --env-file .envs/.env.test -f infra/docker-compose.yml -f infra/docker-compose.test.yml up --build

# ==================
# TESTES
# ==================

#unit-tests
unit-test:
	./mvnw -Dtest="com/gestaosla/backend/unit/**" test

#integration-tests
integration-test:
	./mvnw -Dtest="com/gestaosla/backend/integration/**" test

# Testes de mutação (PIT): relatório em target/pit-reports/index.html
.PHONY: mutation-test
mutation-test:
	TZ=UTC ./mvnw -Pmutacao test-compile org.pitest:pitest-maven:mutationCoverage

.PHONY: load-test load-test-smoke
load-test:
	./scripts/carga/executar.py baseline

load-test-smoke:
	./scripts/carga/executar.py smoke


.PHONY: regenerar-contratos
regenerar-contratos:
	./mvnw -Dtest=OpenApiContratoTest,SchemaNotificacaoTest -Dcontratos.regenerar=true test
