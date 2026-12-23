# Nexo Finance

O Nexo Finance é uma aplicação de gestão financeira pessoal para organizar gastos por categoria e planejar quanto ainda pode ser gasto. O repositório reúne uma API backend em Spring Boot e uma aplicação frontend em Angular 19, com SCSS e Angular Material 3.

## Funcionalidades Implementadas

### Conta e acesso
- **Cadastro, login com e-mail e senha ou com Google**, e recuperação de senha por e-mail. A API usa JWT.
- **Onboarding guiado**: renda, gastos fixos e primeiros tetos na primeira entrada.
- **Painel administrativo** com perfis de acesso (RBAC) para gerir usuários.

### Finanças
- **Carteira**: conta corrente, poupança, dinheiro, investimentos e cartões de crédito, com arquivar, reativar e excluir.
- **Categorias e subcategorias**: as do sistema aparecem como sugestões que a pessoa adota; as próprias podem ser arquivadas, restauradas ou excluídas quando nunca foram usadas.
- **Lançamentos** de receitas e despesas, pagos ou a pagar, com filtro por mês.
- **Tetos por categoria** com alertas em quatro faixas (normal, aviso, teto atingido e estourado), percentual de aviso configurável e tetos recorrentes, que valem todo mês até serem editados ou excluídos.
- **Cartões de crédito** com fechamento e vencimento próprios (dias úteis e feriados considerados):
  - cada compra entra na fatura certa e conta no teto do mês de planejamento dessa fatura, sem mudar a data real da compra;
  - faturas com pagamento total, parcial ou antecipado; pagar a fatura não conta no teto de novo;
  - **compra parcelada** de 1 a 24 vezes, uma parcela em cada fatura;
  - **estorno** ligado a uma compra ou avulso, lançado direto pelo cartão; ele desconta da fatura e libera o teto.
- **Compromissos futuros**: a tela inicial mostra quanto já está comprometido nos próximos meses (parcelas, compras depois do fechamento e contas lançadas para frente).

Todas as regras isolam os dados por usuário. As regras de planejamento, cartões e faturas estão na [issue #86](https://github.com/Italo61-dev/Nexo-Finance/issues/86).

## Roadmap

- **Fases 1 a 4 — Base, autenticação e núcleo financeiro:** entregues.
- **Fase 5 — Frontend financeiro:** entregue (carteira, categorias, lançamentos, tetos, cartões, faturas e tela inicial).
- **Próximos passos:** publicar a primeira versão na `main` ([issue #122](https://github.com/Italo61-dev/Nexo-Finance/issues/122)).

## Stack Tecnológica

- **Backend:** Java 17, Spring Boot, Spring Data JPA, Spring Security, PostgreSQL, Liquibase e Maven.
- **Frontend:** Angular 19, SCSS e Angular Material 3.
- **Ambiente local:** Docker e Docker Compose.
- **Produção:** um container com nginx e Spring Boot, publicado no Heroku.

## Pré-requisitos

- [JDK 17](https://www.oracle.com/java/technologies/downloads/#java17)
- [Apache Maven](https://maven.apache.org/download.cgi)
- [Node.js e npm](https://nodejs.org/)
- [Docker](https://www.docker.com/get-started) e [Docker Compose](https://docs.docker.com/compose/)
- [Git](https://git-scm.com/downloads)

## Clonagem do repositório

### HTTPS

```bash
git clone https://github.com/Italo61-dev/Nexo-Finance.git
```

### SSH

```bash
git clone git@github.com:Italo61-dev/Nexo-Finance.git
```

## Configuração do ambiente

O Docker Compose configura o PostgreSQL para desenvolvimento local.

```bash
cd Nexo-Finance/backend
docker-compose -f docker/docker-compose.yml up -d
```

O banco de dados fica acessível em `localhost:5433`. Para verificar o container:

```bash
docker ps
```

## Executando as aplicações

### Backend

Com o PostgreSQL em execução, a partir de `backend/`:

```bash
./mvnw spring-boot:run
```

A API fica disponível em `http://localhost:8080`, sob o prefixo `/api/v1`. O perfil padrão é `dev`; para outra porta, use a variável `PORT`.

### Frontend

Com as dependências instaladas, a partir de `frontend/`:

```bash
npm install
npm start
```

O proxy configurado em `frontend/proxy.conf.js` encaminha requisições de `/api` para `http://localhost:8080`.

Se o backend estiver em outra porta, informe o endereço pela variável `API_URL`:

```bash
API_URL=http://localhost:18081 npm start
```

Em desenvolvimento, o backend aceita o frontend em qualquer porta de `localhost` ou `127.0.0.1`, então também é possível subir o frontend em outra porta (`npm start -- --port 4300`). Para restringir as origens, use a variável `CORS_ALLOWED_ORIGIN_PATTERNS`. Em produção, apenas a origem definida em `FRONTEND_URL` é aceita.

## Autenticação e Endpoints Principais

A API usa tokens JWT do tipo Bearer nas rotas protegidas.

### Login

- **Rota:** `POST /api/v1/auth/login`
- **Exemplo de requisição:**

  ```json
  {
    "email": "usuario@exemplo.com",
    "password": "SuaSenha123@"
  }
  ```

- **Exemplo de resposta (200 OK):**

  ```json
  {
    "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "tokenType": "Bearer",
    "expiresInSeconds": 86400
  }
  ```

Para rotas protegidas, envie o token no cabeçalho:

```http
Authorization: Bearer <SEU_TOKEN_JWT>
```

### Rotas da API

Todas usam o prefixo `/api/v1` e, exceto cadastro e autenticação, exigem o token.

| Área | Rotas principais |
| --- | --- |
| Autenticação | `POST /auth/login`, `POST /auth/google`, `GET /auth/google/config`, `POST /auth/forgot-password`, `POST /auth/reset-password` |
| Usuários | `POST /users` (cadastro), `GET`/`PUT /users/me` (perfil), `PUT /users/me/password` |
| Onboarding | `GET /onboarding/status`, `POST /onboarding`, `GET /onboarding/summary` |
| Carteira | `GET`/`POST /accounts`, `GET`/`PUT`/`DELETE /accounts/{id}`, `PUT /accounts/{id}/reactivate`, `DELETE /accounts/{id}/permanent` |
| Categorias | `GET`/`POST /categories`, `GET /categories/suggestions`, `POST /categories/suggestions/{id}`, `GET`/`PUT`/`DELETE /categories/{id}`, `PUT /categories/{id}/restore`, `DELETE /categories/{id}/permanent` |
| Subcategorias | `GET`/`POST /categories/{id}/subcategories`, `PUT`/`DELETE /subcategories/{id}`, `GET /subcategories/archived`, `PUT /subcategories/{id}/restore`, `DELETE /subcategories/{id}/permanent` |
| Lançamentos | `GET`/`POST /transactions`, `GET`/`PUT`/`DELETE /transactions/{id}`, `POST /transactions/{id}/refunds` |
| Repetições | `GET`/`POST /recurring-transactions`, `PUT`/`DELETE /recurring-transactions/{id}` |
| Transferências | `GET`/`POST /transfers`, `PUT`/`DELETE /transfers/{id}` |
| Saldo | `PUT /accounts/{id}/balance` |
| Gráficos | `GET /reports/overview` |
| Vencimentos | `GET /due-alerts`, `POST /due-alerts/read` |
| Tetos e alertas | `GET`/`POST /budgets`, `GET`/`PUT`/`DELETE /budgets/{id}`, `POST /budgets/copy`, `GET /budgets/summary`, `GET /budgets/commitments`, `GET /budgets/alerts`, `PATCH /budgets/alerts/{id}/read` |
| Cartões | `GET`/`POST /credit-cards`, `GET`/`PUT /credit-cards/{accountId}`, `GET /credit-cards/{accountId}/cycles`, `GET /credit-cards/{accountId}/cycle`, `GET /credit-cards/cycles/preview` |
| Faturas | `GET /credit-cards/{accountId}/invoices`, `GET /credit-cards/{accountId}/invoices/{dueMonth}`, `POST /credit-cards/{accountId}/invoices/{dueMonth}/payments`, `DELETE /credit-cards/{accountId}/invoices/payments/{paymentId}` |
| Administração | `GET /admin/users`, `GET /admin/users/metrics`, `PATCH /admin/users/{id}/role`, `PATCH /admin/users/{id}/status` |

## Executando os testes

### Backend

A partir de `backend/`:

```bash
./mvnw test
```

### Frontend

A partir de `frontend/`:

```bash
npm test
```

Para rodar uma vez só, sem ficar observando os arquivos (como na esteira):

```bash
npx ng test --watch=false --browsers=ChromeHeadless
```

### Esteira do GitHub

Todo PR para `develop` ou `main` roda:

- **Build and test backend** (`ci-backend.yml`): `./mvnw clean verify` com PostgreSQL.
- **Build and test frontend** (`ci-frontend.yml`): testes em Chrome headless e build de produção, quando `frontend/` muda.
- **dependency-review**: revisão das dependências novas.

## Publicar no Heroku

O app inteiro roda em **um container só**: o nginx entrega as telas e repassa `/api` para o Spring, no mesmo endereço. Os arquivos são o `Dockerfile` e o `heroku.yml` da raiz e a pasta `deploy/`. A lista de configurações está em [`.env.example`](.env.example).

Com o [Heroku CLI](https://devcenter.heroku.com/articles/heroku-cli) instalado e logado (`heroku login`), troque `nexo-finance` pelo nome do seu app:

```bash
# 1. Criar o app usando o Dockerfile
heroku create nexo-finance --stack container

# 2. Banco PostgreSQL (cria DATABASE_URL sozinho)
heroku addons:create heroku-postgresql:essential-0 -a nexo-finance

# 3. Configurações (o JWT_SECRET é gerado na hora e não fica salvo em lugar nenhum)
heroku config:set -a nexo-finance \
  JWT_SECRET="$(openssl rand -base64 48)" \
  FRONTEND_URL="https://nexo-finance.herokuapp.com" \
  GOOGLE_CLIENT_ID="seu-client-id.apps.googleusercontent.com"

# 4. Plano que não desliga sozinho
heroku ps:type web=basic -a nexo-finance
```

**E-mail da recuperação de senha:** funciona com qualquer servidor SMTP (porta 587 com STARTTLS). Sem ele, o app funciona, mas o e-mail não sai. Exemplo com Gmail (precisa da verificação em duas etapas e de uma [senha de app](https://myaccount.google.com/apppasswords)):

```bash
heroku config:set -a nexo-finance \
  MAIL_HOST=smtp.gmail.com MAIL_PORT=587 \
  MAIL_USERNAME="seu-email@gmail.com" MAIL_FROM="seu-email@gmail.com" \
  MAIL_PASSWORD="senha-de-app"
```

**Publicar:** no painel do Heroku, em *Deploy*, conecte o repositório do GitHub e ligue o *Automatic deploys* na branch `main`. Cada merge na `main` monta e publica o app. Para publicar na mão: `git push https://git.heroku.com/nexo-finance.git main`.

**Domínio próprio (opcional):** `heroku domains:add seu-dominio.app -a nexo-finance`, crie no seu provedor de domínio o registro DNS que o comando mostrar e ligue o certificado com `heroku certs:auto:enable -a nexo-finance`. Depois, atualize `FRONTEND_URL` e libere o novo endereço no Google.

**Testar a imagem no seu computador:**

```bash
docker build -t nexo-finance .
docker run --rm -p 8080:8080 \
  -e SPRING_DATASOURCE_URL="jdbc:postgresql://host.docker.internal:5433/nexo_finance?sslmode=disable" \
  -e SPRING_DATASOURCE_USERNAME=postgres -e SPRING_DATASOURCE_PASSWORD=postgres \
  -e JWT_SECRET="$(openssl rand -base64 48)" -e FRONTEND_URL=http://localhost:8080 \
  --add-host=host.docker.internal:host-gateway nexo-finance
```

## Estrutura de pastas

```text
.
├── .github/                 # Workflows e configuração do GitHub
├── backend/
│   ├── docker/              # Docker Compose do PostgreSQL
│   └── src/
│       ├── main/            # Aplicação, configurações e migrations Liquibase
│       └── test/            # Testes unitários e de integração
├── deploy/                  # nginx e script de início do container de produção
├── frontend/
│   ├── public/              # Arquivos públicos
│   └── src/
│       └── app/
│           ├── core/        # Layout, guards, interceptors e serviços
│           ├── features/    # Telas e funcionalidades
│           └── shared/      # Componentes compartilhados
├── Dockerfile               # Imagem de produção (telas + API)
├── heroku.yml               # Publicação no Heroku
├── CHANGELOG.md
└── README.md
```

## Contribuição

1. **Faça um fork** do repositório.
2. **Crie uma branch** para sua alteração: `git checkout -b feature/sua-feature`.
3. **Implemente as mudanças** e execute os testes.
4. **Crie um commit** com uma mensagem descritiva.
5. **Envie sua branch** e abra um Pull Request para `develop`.

## Licença

Este projeto está licenciado sob a [MIT License](LICENSE).
