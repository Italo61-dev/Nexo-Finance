# Nexo Finance

O Nexo Finance é uma aplicação de gestão financeira pessoal para organizar gastos por categoria e planejar quanto ainda pode ser gasto. O repositório reúne uma API backend em Spring Boot e uma aplicação frontend em Angular 19, com SCSS e Angular Material 3.

## Funcionalidades Implementadas

- **Autenticação com JWT** para proteger os recursos da API.
- **Categorias e subcategorias**: categorias globais são somente leitura; categorias do usuário podem ser desativadas logicamente, com isolamento por usuário.
- **Telas de autenticação** para login, cadastro e recuperação de senha.

## Roadmap

- **Fase 4 — Núcleo financeiro (em andamento):** contas, tetos e alertas, lançamentos, planejamento mensal, cartões e faturas. A [issue #86](https://github.com/Italo61-dev/Nexo-Finance/issues/86) é a fonte única das regras de planejamento, cartões e faturas.
- **Fase 5 — Frontend financeiro:** começa pela [issue #89](https://github.com/Italo61-dev/Nexo-Finance/issues/89), com as telas de categorias e subcategorias.

> **Regra definida; implementação pendente:** o mês de planejamento da fatura define qual teto a compra consome; pagar a fatura não consome o teto novamente.

## Stack Tecnológica

- **Backend:** Java 17, Spring Boot, Spring Data JPA, Spring Security, PostgreSQL, Liquibase e Maven.
- **Frontend:** Angular 19, SCSS e Angular Material 3.
- **Ambiente local:** Docker e Docker Compose.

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

A API fica disponível em `http://localhost:8080`, sob o prefixo `/api/v1`.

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

### Categorias e subcategorias

As rotas abaixo usam o prefixo `/api/v1`:

| Método | Rota |
| --- | --- |
| `GET` | `/categorias` |
| `POST` | `/categorias` |
| `GET` | `/categorias/{id}` |
| `PUT` | `/categorias/{id}` |
| `DELETE` | `/categorias/{id}` |
| `GET` | `/categorias/{id}/subcategorias` |
| `POST` | `/categorias/{id}/subcategorias` |
| `PUT` | `/subcategorias/{id}` |
| `DELETE` | `/subcategorias/{id}` |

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

## Estrutura de pastas

```text
.
├── .github/                 # Workflows e configuração do GitHub
├── backend/
│   ├── docker/              # Docker Compose do PostgreSQL
│   └── src/
│       ├── main/            # Aplicação, configurações e migrations Liquibase
│       └── test/            # Testes unitários e de integração
├── frontend/
│   ├── public/              # Arquivos públicos
│   └── src/
│       └── app/
│           ├── core/        # Layout, guards, interceptors e serviços
│           ├── features/    # Telas e funcionalidades
│           └── shared/      # Componentes compartilhados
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
