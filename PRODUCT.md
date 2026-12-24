# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Pessoas comuns que querem controlar o próprio dinheiro, sem precisar entender de finanças, usando principalmente o celular.

Público secundário: administradores, que gerenciam usuários pelo painel administrativo.

## Product Purpose

O Nexo Finance dá à pessoa controle total da sua vida financeira: registrar o que entra e o que sai, organizar contas e cartões e saber quanto ainda pode gastar.

Sucesso é a pessoa abrir o app e entender sua situação sem ajuda.

## Positioning

O Nexo mostra quanto ainda dá para gastar em cada categoria já considerando o cartão: cada compra entra na fatura certa e conta no teto do mês em que essa fatura foi planejada, inclusive as parcelas. Pagar a fatura não conta o gasto de novo.

## Operating Context

- Uso principal no celular, pelo navegador.
- Primeira entrada com um passo a passo: renda, gastos fixos e primeiros tetos.
- Telas atuais: início, lançamentos, tetos, categorias, carteira (contas e cartões), perfil e administração.
- Idioma: português do Brasil. Valores em reais.

## Capabilities and Constraints

**Já existe**
- Entrada com e-mail e senha ou com Google, e recuperação de senha.
- Carteira: conta corrente, poupança, dinheiro, investimentos e cartões de crédito.
- Categorias e subcategorias, sugeridas pelo sistema ou criadas pela pessoa.
- Lançamentos de receitas e despesas, pagos ou a pagar.
- Tetos por categoria com quatro faixas: normal, aviso, teto atingido e estourado. Podem se repetir todo mês.
- Cartões com fechamento e vencimento próprios, compras de 1 a 24 parcelas, estornos e pagamento total, parcial ou antecipado da fatura.
- Compromissos futuros na tela inicial.

**Em aberto**
- Cofrinho: citado pelo dono do produto como parte da proposta, mas ainda não existe uma função própria no código. Hoje só é possível criar uma conta (por exemplo, poupança) com esse nome. Não apresentar como pronto. Falta definir como funciona (meta, prazo, de onde sai o dinheiro).

**Regras que não mudam**
- O que já foi usado é arquivado, não apagado. Excluir de vez só vale para o que nunca foi usado.
- Os dados de cada pessoa são isolados dos dados das outras.

**Palavras usadas no app**
- Carteira, lançamento, teto, fatura, parcela, estorno, categoria, subcategoria, arquivar e restaurar.

## Brand Commitments

- Nome: Nexo Finance.
- Voz: português simples do dia a dia, sem termos técnicos de finanças.
- Arquivos existentes: ícone em `frontend/public/favicon.svg` e logos de bancos em `frontend/public/banks/` (origem em `frontend/public/banks/FONTES.md`).

## Evidence on Hand

- Termos de uso e privacidade: `frontend/public/termos.html` e `frontend/public/privacidade.html`.
- Não foram fornecidos depoimentos, número de usuários, prêmios, imprensa ou preços. Não inventar.

## Product Principles

1. **Responder primeiro "quanto ainda posso gastar?"** Essa é a pergunta central do app.
2. **Celular em primeiro lugar.** Toda tela é pensada primeiro para o celular; as listas usam o gesto de deslizar para mostrar as ações.
3. **Falar simples.** Se a pessoa precisa entender de finanças para ler a tela, o texto está errado.
4. **Nunca perder o histórico.** Arquivar no lugar de apagar, sempre com como restaurar.
5. **Servir a todos.** Acessibilidade faz parte de toda tela, não é etapa final.

## Accessibility & Inclusion

- Bom contraste, letras legíveis e uso completo com leitor de tela.
- Ações feitas por gesto também precisam de um caminho sem gesto.
- Nível formal (por exemplo, WCAG AA) ainda não definido.
