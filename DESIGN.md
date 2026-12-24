---
name: Nexo Finance
description: Painel financeiro pessoal, escuro por padrão, que mostra de relance quanto ainda dá para gastar.
colors:
  primary: "#00A859"
  primary-hover: "#00BF65"
  primary-dark: "#006B3C"
  primary-light: "#E6F7EF"
  neon: "#1BF089"
  danger: "#E53935"
  warning: "#F59E0B"
  info: "#3B82F6"
  background: "#0B1210"
  surface: "#131A17"
  surface-secondary: "#1A2420"
  surface-hover: "#22302A"
  border: "#23302A"
  border-subtle: "#1C2723"
  text-primary: "#F2F7F4"
  text-secondary: "#A0B2AA"
  text-muted: "#8A9C94"
  background-light: "#F7F9F8"
  surface-light: "#FFFFFF"
  surface-secondary-light: "#F0F4F2"
  surface-hover-light: "#E9EFEF"
  border-light: "#E2E8E5"
  border-subtle-light: "#EDF2EF"
  text-primary-light: "#0F1F17"
  text-secondary-light: "#4A5B53"
  text-muted-light: "#5E6F67"
  primary-fill: "#008547"
  primary-fill-hover: "#00743E"
  danger-fill: "#D32F2F"
  warning-fill: "#B45309"
  info-fill: "#2563EB"
  primary-text: "#33CC85"
  danger-text: "#FF8A84"
  warning-text: "#F59E0B"
  info-text: "#6AA9FF"
  primary-text-light: "#00663A"
  danger-text-light: "#B3261E"
  warning-text-light: "#8A4B00"
  info-text-light: "#1D4ED8"
  chart-income: "#338CED"
  chart-expense: "#E76624"
typography:
  display:
    fontFamily: "'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif"
    fontSize: "28px"
    fontWeight: 800
    letterSpacing: "-0.02em"
    fontFeature: "'tnum'"
  headline:
    fontFamily: "'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif"
    fontSize: "26px"
    fontWeight: 800
    letterSpacing: "-0.02em"
  title:
    fontFamily: "'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif"
    fontSize: "16px"
    fontWeight: 700
  body:
    fontFamily: "'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif"
    fontSize: "15px"
    fontWeight: 600
  caption:
    fontFamily: "'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif"
    fontSize: "13px"
    fontWeight: 400
  label:
    fontFamily: "'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif"
    fontSize: "12px"
    fontWeight: 700
    letterSpacing: "0.06em"
rounded:
  xs: "4px"
  sm: "8px"
  md: "12px"
  lg: "16px"
  xl: "20px"
  full: "9999px"
components:
  button-primary:
    backgroundColor: "{colors.primary-fill}"
    textColor: "#FFFFFF"
    rounded: "{rounded.md}"
    padding: "0.65rem 1.25rem"
    height: "44px"
  button-primary-hover:
    backgroundColor: "{colors.primary-fill-hover}"
  button-secondary:
    backgroundColor: "{colors.surface-secondary}"
    textColor: "{colors.text-primary}"
    rounded: "{rounded.md}"
    padding: "0.65rem 1.25rem"
    height: "44px"
  button-secondary-hover:
    backgroundColor: "{colors.surface-hover}"
  button-outline:
    textColor: "{colors.neon}"
    rounded: "{rounded.md}"
    padding: "0.65rem 1.25rem"
    height: "44px"
  button-danger:
    backgroundColor: "{colors.danger-fill}"
    textColor: "#FFFFFF"
    rounded: "{rounded.md}"
    padding: "0.65rem 1.25rem"
    height: "44px"
  button-ghost:
    textColor: "{colors.text-secondary}"
    rounded: "{rounded.md}"
    padding: "0.65rem 1.25rem"
    height: "44px"
  fab:
    backgroundColor: "{colors.primary-fill}"
    textColor: "#FFFFFF"
    rounded: "18px"
    size: "58px"
  chip:
    textColor: "{colors.text-secondary}"
    rounded: "{rounded.full}"
    padding: "0 14px"
    height: "34px"
  chip-active:
    textColor: "{colors.primary-text}"
  search-field:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.text-primary}"
    rounded: "{rounded.full}"
    padding: "0 14px"
    height: "46px"
  select-field:
    backgroundColor: "{colors.surface-secondary}"
    textColor: "{colors.text-primary}"
    rounded: "{rounded.md}"
    height: "48px"
  panel:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.text-primary}"
    rounded: "{rounded.xl}"
    padding: "16px"
  list-card:
    backgroundColor: "{colors.surface}"
    rounded: "{rounded.lg}"
  bottom-nav:
    rounded: "{rounded.full}"
    height: "68px"
    padding: "0 10px"
---

# Design System: Nexo Finance

## Overview

**Creative North Star: "Painel do carro"**

A pessoa bate o olho e sabe quanto ainda tem no tanque. O número que importa vem grande, a barra mostra o quanto já foi, e a cor só muda quando há algo para avisar. O resto da tela fica quieto.

O visual é moderno, calmo e confiável: fundo verde quase preto, superfícies em tons próximos, uma única família de letras e o verde esmeralda como cor de ação. O modo escuro é o padrão; o claro é uma opção completa, com os mesmos papéis de cor.

A calma vem da contenção. As telas evitam muitos cartões de números amontoados, verde neon em excesso, brilhos e degradês no dia a dia e cara de planilha, com tabela apertada e letra pequena.

**Key Characteristics:**
- Escuro por padrão, com tema claro equivalente.
- Um número principal por tela, grande e pesado.
- Verde para agir e para "está tudo bem"; amarelo e vermelho só para avisar.
- Listas agrupadas em um único cartão, com linhas altas e fáceis de tocar.
- Formas arredondadas e navegação flutuante embaixo no celular.

## Colors

Verde esmeralda sobre um preto esverdeado, com cores de aviso usadas só quando significam algo. Os valores ficam em `frontend/src/styles.scss`, como variáveis `--nexo-*`.

### Primary
- **Esmeralda Nexo** (#00A859): marca, contorno de foco, barra do teto em situação normal e fundos suaves.
- **Esmeralda Clara** (#00BF65): variação clara da marca.
- **Verde Botão** (#008547; com o mouse em cima, #00743E): fundo de todo botão com texto branco.
- **Verde Texto** (#33CC85 no escuro, #00663A no claro): link, item ativo e receita.
- **Esmeralda Profunda** (#006B3C) e **Névoa Verde** (#E6F7EF): texto e fundo do item ativo no tema claro.
- **Neon** (#1BF089): pequenos destaques no tema escuro, como o item ativo do menu lateral e o contorno do botão secundário.

### Secondary
- **Vermelho Alerta** (#E53935): despesa, erro, exclusão, vencido, teto atingido ou estourado.
- **Âmbar Atenção** (#F59E0B): teto chegando perto, fatura fechada, conta pendente, arquivar.
- **Azul Informação** (#3B82F6): recado neutro, conta corrente e ação de editar.
- Em texto e ícone, use a versão `--nexo-*-text` do tema; em botão com texto branco, a versão `--nexo-*-fill`. As cores acima ficam para barras, pontos e fundos suaves.
- Cada uma tem um fundo suave da própria cor a 12% (`--nexo-*-bg`), usado atrás de ícones e etiquetas.

### Tertiary
- **Azul Entrada** (#338CED) e **Laranja Saída** (#E76624): só em gráficos. No tema claro, passam a #257DE0 e #F47230. Foram testadas para daltonismo.

### Neutral
- **Noite** (#0B1210): fundo da página.
- **Grafite Verde** (#131A17): cartões, painéis e listas.
- **Grafite Elevado** (#1A2420) e **Grafite Toque** (#22302A): superfície interna e estado com o mouse em cima.
- **Linha** (#23302A) e **Linha Suave** (#1C2723): contorno de cartões e divisão entre linhas.
- **Texto** (#F2F7F4), **Texto de Apoio** (#A0B2AA) e **Texto Discreto** (#8A9C94): três níveis de importância.
- No tema claro, os mesmos papéis usam os valores terminados em `-light` no cabeçalho deste arquivo.

### Named Rules

**The Luz do Painel Rule.** Amarelo e vermelho só acendem quando há algo para avisar. Se a cor não informa um estado, ela não entra.

**The Neon Raro Rule.** O neon aparece só em detalhes pequenos do tema escuro. Nunca em blocos, fundos ou textos longos.

**The Gráfico Separado Rule.** Gráficos usam azul e laranja, nunca o verde e o vermelho do app, que se confundem para quem tem daltonismo.

**The Cor Acompanhada Rule.** Todo estado indicado por cor vem também com texto ou ícone.

## Typography

**Display Font:** Plus Jakarta Sans (com -apple-system, Segoe UI e Roboto de reserva)
**Body Font:** Plus Jakarta Sans

Uma família só. A hierarquia vem do peso e do tamanho: números e títulos muito pesados, apoio leve e discreto.

### Hierarchy
- **Display** (800, 28px, -0.02em): o número principal, como total da carteira e resumo dos tetos. Nos tetos, sobe para 32px a partir de 768px.
- **Headline** (800, 26px, -0.02em): título da tela. Nas telas de lista, sobe para 28px a partir de 768px.
- **Title** (700, 16px): título de painel.
- **Body** (600, 15px): nome do item em uma linha de lista.
- **Caption** (400, 13px): legenda, data e texto de apoio.
- **Label** (700, 12px, 0.06em, maiúsculas): nome de grupo em listas.

### Named Rules

**The Número Alinhado Rule.** Valores em dinheiro usam algarismos de mesma largura (`font-variant-numeric: tabular-nums`) e não quebram de linha.

## Layout

A base é o celular, em uma coluna. Telas maiores ganham respiro, não mais informação.

- **Larguras:** listas até 760px, tela inicial até 1200px e área geral até 1440px, sempre centralizadas.
- **Espaços:** 16px entre blocos no celular e 20px nas listas a partir de 768px; 16px dentro dos painéis; 8px a 12px entre itens próximos.
- **Mudanças de tela:** até 600px, as janelas viram gaveta ou tela cheia; a partir de 768px, o botão flutuante dá lugar ao botão no topo; acima de 1024px, a barra de baixo dá lugar ao menu lateral (260px, ou 80px recolhido).
- **Área segura:** o conteúdo reserva espaço para a barra de baixo e para a borda do aparelho (`env(safe-area-inset-bottom)`).

## Elevation & Depth

A profundidade vem primeiro dos tons: fundo, superfície e superfície elevada, separados por contornos de 1px. Painéis e listas das telas não têm sombra. A sombra fica para o que flutua.

### Shadow Vocabulary
- **Cartão** (`0 8px 24px rgba(0, 0, 0, 0.45)`; claro: `0 8px 24px rgba(15, 31, 23, 0.05)`): componente de cartão compartilhado.
- **Barra de baixo** (`0 10px 30px rgba(0, 0, 0, 0.28)`): navegação flutuante, com desfoque de 14px.
- **Lista aberta** (`0 18px 40px rgba(0, 0, 0, 0.28)`): opções e calendário.
- **Botão flutuante** (`0 10px 24px rgba(0, 168, 89, 0.25), 0 4px 10px rgba(0, 0, 0, 0.3)`): botão de adicionar no celular.

### Named Rules

**The Só Flutua Quem Flutua Rule.** Sombra forte é para o que fica por cima da tela. Conteúdo parado se separa por tom e contorno.

## Shapes

Cantos sempre arredondados, com o tamanho acompanhando a peça:

- **12px:** botões, campos de escolha e fundo de ícones.
- **16px:** cartões de lista e mensagens rápidas.
- **20px:** painéis e janelas. No celular, a gaveta usa 24px só em cima.
- **Pílula (9999px):** busca, filtros, abas, etiquetas, barras de progresso e navegação de baixo.

Contornos têm 1px. Ícones são do Material Icons, em geral com 20px dentro de um quadrado de 36px ou 40px com fundo suave.

## Components

### Buttons
Firmes e diretos, com resposta leve ao toque.
- **Forma:** cantos de 12px; alturas de 36px, 44px e 52px. O botão "novo" no topo das listas é uma pílula.
- **Principal:** fundo Esmeralda Nexo e texto branco, com brilho verde suave (`0 4px 14px`).
- **Outros:** secundário (superfície elevada com contorno), contorno (neon no escuro, verde no claro), perigo (vermelho) e discreto (sem fundo).
- **Estados:** com o mouse em cima, o fundo escurece; com foco, anel verde de 3px; ao apertar, encolhe para 98%; desativado, 55% de opacidade; carregando, um círculo girando no lugar do texto.
- **Flutuante:** 58px, cantos de 18px, só no celular.

### Chips
- **Filtros:** pílula de 34px com contorno. Ativo: fundo verde suave, texto verde e sem contorno.
- **Etiquetas de estado:** pílula pequena (11px, peso 700), com texto na cor do estado sobre o fundo suave dela.

### Cards / Containers
- **Painel:** superfície com contorno, cantos de 20px e 16px de espaço interno.
- **Cartão de lista:** um só cartão para o grupo inteiro, cantos de 16px, linhas separadas por Linha Suave. Cada linha tem no mínimo 64px de altura.

### Inputs / Fields
- **Busca:** pílula de 46px; no foco, o contorno fica verde.
- **Escolha:** 48px, cantos de 12px; aberta ou com foco, contorno verde e anel de 3px. Com erro, contorno vermelho.
- **Opções:** linhas de 44px; a escolhida fica verde com um sinal de certo.

### Navigation
- **Celular:** pílula flutuante de 68px embaixo. O item atual mostra só o ícone, verde e destacado; os outros mostram ícone e nome.
- **Computador:** menu lateral. O item atual tem fundo verde suave e texto neon no escuro, ou verde profundo no claro.

### Barra de teto
É o "marcador de combustível" do app. Barra em pílula de 8px (10px no resumo), com um risco que marca o ponto de aviso. Verde no normal, âmbar no aviso, vermelho no limite ou estourado, sempre com etiqueta escrita.

### Linha com deslizar
No celular, deslizar para a esquerda mostra as ações, com 76px cada: azul para editar, âmbar para arquivar, vermelho para excluir e verde para restaurar. Uma linha aberta por vez. No computador, as ações aparecem ao passar o mouse; para leitores de tela, há o botão "Mais opções".

### Fatura
Mostra um cartão desenhado em pé (84px de largura), o valor grande (22px, peso 800), a etiqueta de estado e as datas. Com mais de uma fatura, vira um carrossel com a próxima aparecendo na beirada.

## Do's and Don'ts

### Do:
- **Do** começar cada tela pelo número ou resposta que a pessoa veio buscar.
- **Do** usar as variáveis `--nexo-*` de `frontend/src/styles.scss`, para os dois temas funcionarem.
- **Do** aproveitar a base das telas de lista (`frontend/src/app/shared/styles/_list-page.scss`) e os componentes de `frontend/src/app/shared/components/`.
- **Do** manter áreas de toque com pelo menos 44px em peças novas.
- **Do** oferecer um caminho sem gesto para toda ação de deslizar.
- **Do** respeitar quem prefere menos movimento (`prefers-reduced-motion`).
- **Do** conferir o contraste: texto comum precisa de 4,5:1. Para isso, use `--nexo-*-text` em texto e `--nexo-*-fill` atrás de texto branco, nunca a cor base.

### Don't:
- **Don't** encher a tela de cartões de números. Um resumo e uma lista resolvem.
- **Don't** usar neon (#1BF089) em áreas grandes ou em texto longo.
- **Don't** usar brilhos e degradês nas telas do dia a dia.
- **Don't** montar tela com cara de planilha: tabela apertada, letra pequena, muitas colunas.
- **Don't** usar verde e vermelho juntos em gráficos.
- **Don't** colocar um cartão dentro do outro quando uma linha divisória basta.
