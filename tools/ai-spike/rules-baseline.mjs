// Deterministic baseline for the Planner AI spike.
// Extracts a transaction draft from a bank notification using regex/keyword rules.

export function normalize(value) {
  return String(value ?? "")
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/\s+/g, " ")
    .trim();
}

function shiftDate(isoDate, deltaDays) {
  const date = new Date(`${isoDate}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + deltaDays);
  return date.toISOString().slice(0, 10);
}

function parseDate(text, referenceDate) {
  const n = normalize(text);
  if (/\bontem\b/.test(n)) return shiftDate(referenceDate, -1);
  if (/\bhoje\b/.test(n)) return referenceDate;
  const explicit = n.match(/\b(\d{1,2})\/(\d{1,2})(?:\/(\d{2,4}))?\b/);
  if (explicit) {
    const day = Number(explicit[1]);
    const month = Number(explicit[2]);
    let year = explicit[3] ? Number(explicit[3]) : Number(referenceDate.slice(0, 4));
    if (year < 100) year += 2000;
    if (month >= 1 && month <= 12 && day >= 1 && day <= 31) {
      return `${year}-${String(month).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
    }
  }
  return referenceDate;
}

function parseAmountCents(text) {
  const n = normalize(text);
  const match = n.match(/r\$\s*([\d.]+),(\d{2})/);
  if (!match) return null;
  const reais = match[1].replace(/\./g, "");
  const cents = match[2];
  return Number(reais) * 100 + Number(cents);
}

function inferKind(text, title) {
  const n = normalize(`${title} ${text}`);

  const ignorePatterns = [
    /\bcodigo (de verificacao|pix)\b/,
    /\botp\b/,
    /\bsenha\b/,
    /\bpromocao\b/,
    /\boferta\b/,
    /\blimite\b/,
    /\bfatura (fechou|fechada|disponivel)\b/,
    /\bcartao\b.*\bbloqueado\b/,
    /\bboleto\b.*\b(gerado|vence|vencimento)\b/,
    /\bdisponiveis para emprestimo\b/,
    /\bagendad[oa]\b/,
    /\bcupom\b/,
    /\bsaldo e de\b/,
    /\bacumulou\b/,
    /\brecusada\b/,
    /\bpendente de aprovacao\b/,
  ];
  if (ignorePatterns.some((pattern) => pattern.test(n))) return "IGNORE";

  const incomePatterns = [
    /\brecebeu\b/,
    /\brecebido\b/,
    /\brecebida\b/,
    /\bcreditado\b/,
    /\bcreditada\b/,
    /\bestorno\b/,
    /\brendimento\b/,
    /\bdeposito\b/,
    /\bsalario\b/,
    /\brenda extra\b/,
  ];
  if (incomePatterns.some((pattern) => pattern.test(n))) return "INCOME";

  const expensePatterns = [
    /\bcompra\b/,
    /\bpagamento\b/,
    /\bpagou\b/,
    /\bpix enviado\b/,
    /\benviou\b/,
    /\benviada\b/,
    /\btransferencia enviada\b/,
    /\btransferiu\b/,
    /\bdebito automatico\b/,
    /\bboleto\b/,
    /\bdas\b.*\bpago\b/,
    /\bemprestimo\b/,
  ];
  if (expensePatterns.some((pattern) => pattern.test(n))) return "EXPENSE";

  return "IGNORE";
}

function stripMerchant(value) {
  return value
    .replace(/\s+(aprovada|aprovado|realizado|realizada|recebido|recebida|paga|pago)\b.*$/i, "")
    .replace(/\s+(em|as|às)\s+\d{1,2}\/\d{1,2}.*$/i, "")
    .replace(/\s+(via pix|no credito|no debito)\b/i, "")
    .replace(/[.,;:]+$/g, "")
    .trim();
}

function inferDescription(text) {
  const raw = String(text ?? "").trim();
  const nRaw = raw;

  // Salary has no merchant/person; use a canonical description.
  if (/\bsalario\b/i.test(normalize(raw)) && /\b(creditado|creditada|recebido)\b/i.test(normalize(raw))) {
    return "Salário";
  }

  // Explicit merchant after "em" (purchases / bill payments).
  let match = nRaw.match(/\bem\s+(.+?)(?=\s+em\s+\d|\s+às\s+\d|\s+as\s+\d|\s+(?:aprovada|aprovado|realizado|realizada)\b|[.,]|$)/i);
  if (match) {
    const candidate = stripMerchant(match[1]);
    if (candidate && !/^r\$/i.test(candidate)) return candidate;
  }

  // Transfers / Pix sent: "para <person/merchant>".
  match = nRaw.match(/\bpara\s+(.+?)(?=\s+via\s+Pix\b|[.,]|$)/i);
  if (match) {
    const candidate = stripMerchant(match[1]);
    if (candidate && !/^r\$/i.test(candidate)) return candidate;
  }

  // Bill / debt descriptions before the amount.
  match = nRaw.match(/^(.+?)\s*:\s*r\$\s*[\d.,]+/i);
  if (match) {
    const candidate = stripMerchant(
      match[1]
        .replace(/^(pagamento|conta|debito automatico|débito automático)\s+(de\s+)?/i, "")
        .replace(/\s+(realizado|realizada|paga|pago|com sucesso)\b/gi, ""),
    );
    if (candidate && !/^(conta|pagamento)$/i.test(normalize(candidate))) return candidate;
  }

  // "referente a/à" or "da/do" for received income / bill detail.
  match = nRaw.match(/\breferente\s+(?:a|à)\s+(.+?)(?=[.,]|$)/i);
  if (match) {
    const candidate = stripMerchant(match[1]);
    if (candidate) return candidate;
  }
  match = nRaw.match(/\bda\s+(.+?)(?=[.,]|$)/i);
  if (match && !/\br\$/i.test(match[1])) {
    const candidate = stripMerchant(match[1]);
    if (candidate) return candidate;
  }

  // Received from someone: "de <person/merchant>" (avoid "de R$" and "de <month>").
  match = nRaw.match(/\bde\s+(?!r\$)(.+?)(?=[.,]|$)/i);
  if (match) {
    const candidate = stripMerchant(match[1]);
    if (candidate && !/^(janeiro|fevereiro|marco|março|abril|maio|junho|julho|agosto|setembro|outubro|novembro|dezembro)$/i.test(normalize(candidate))) {
      return candidate;
    }
  }

  // Payment/debt before amount without colon: "Pagamento de empréstimo de R$ ..."
  match = nRaw.match(/^(?:pagamento|conta)\s+de\s+(.+?)\s+de\s+r\$/i);
  if (match) return stripMerchant(match[1]);

  // Fallback keywords for known descriptions.
  const n = normalize(raw);
  if (/\bdeposito\b/.test(n)) return "Depósito";
  if (/\brendimento\b/.test(n)) return "Rendimento";
  if (/\baluguel\b/.test(n)) return "Aluguel";
  if (/\bemprestimo\b/.test(n)) return "empréstimo";
  if (/\bdas\b/.test(n)) return "DAS de MEI";
  if (/\bfaculdade\b/.test(n)) return "Faculdade";
  if (/\binternet\b/.test(n)) return "internet";
  if (/\benergia\b/.test(n)) return "Energia elétrica";
  if (/\bagua\b/.test(n)) return "conta de água";
  return raw.slice(0, 80);
}

const EXPENSE_CATEGORY_RULES = [
  ["Alimentação", ["padaria", "mercado", "supermercado", "restaurante", "ifood", "sabor caseiro"]],
  ["Transporte", ["uber", "estacionamento", "posto", "shell", "auto center", "oficina"]],
  ["Saúde", ["farmacia", "drogaria", "academia", "smart fit"]],
  ["Educação", ["escola", "idiomas", "faculdade", "livraria"]],
  ["Lazer", ["cinema"]],
  ["Compras", ["magazine", "roupas", "loja de moveis"]],
  ["Serviços e assinaturas", ["netflix"]],
  ["Pets", ["pet shop", "pets"]],
  ["Moradia", ["energia", "internet", "agua", "aluguel", "condominio"]],
  ["Dívidas e empréstimos", ["emprestimo"]],
  ["Impostos e taxas", ["das", "imposto"]],
];

function inferCategory(kind, text, description) {
  const n = normalize(`${text} ${description ?? ""}`);
  if (kind === "INCOME") {
    if (/\bsalario\b/.test(n)) return "Salário";
    if (/\brenda extra\b|\bfreelance\b|\bvenda\b|\baluguel\b/.test(n)) return "Renda extra";
    return "Outros";
  }
  for (const [category, keywords] of EXPENSE_CATEGORY_RULES) {
    if (keywords.some((keyword) => n.includes(keyword))) return category;
  }
  return "Outros";
}

export function extractRules(input) {
  const { referenceDate, app, title, text } = input;
  const combined = `${title}. ${text}`;
  const kind = inferKind(text, title);
  if (kind === "IGNORE") {
    return { kind, amountCents: null, date: null, description: null, category: null };
  }
  const amountCents = parseAmountCents(text);
  if (!amountCents) {
    return { kind: "IGNORE", amountCents: null, date: null, description: null, category: null };
  }
  const date = parseDate(combined, referenceDate);
  const description = inferDescription(text);
  const category = inferCategory(kind, text, description);
  return { kind, amountCents, date, description, category, app };
}

export function normalizePrediction(raw) {
  if (!raw || typeof raw !== "object") return null;
  const kind = raw.kind ?? raw.type;
  if (!["EXPENSE", "INCOME", "IGNORE"].includes(kind)) return null;

  let amountCents = null;
  if (typeof raw.amountCents === "number" && Number.isFinite(raw.amountCents)) {
    amountCents = Math.round(raw.amountCents);
  } else if (typeof raw.amount_cents === "number" && Number.isFinite(raw.amount_cents)) {
    amountCents = Math.round(raw.amount_cents);
  } else if (typeof raw.amount === "string") {
    const n = normalize(raw.amount).replace(/[^\d,.]/g, "");
    const commaDecimal = n.match(/^([\d.]+),(\d{2})$/);
    const dotDecimal = n.match(/^(\d+)\.(\d{2})$/);
    const thousands = n.match(/^(\d{1,3}(?:\.\d{3})+)$/);
    if (commaDecimal) amountCents = Number(commaDecimal[1].replace(/\./g, "")) * 100 + Number(commaDecimal[2]);
    else if (dotDecimal) amountCents = Number(dotDecimal[1]) * 100 + Number(dotDecimal[2]);
    else if (thousands) amountCents = Number(thousands[1].replace(/\./g, "")) * 100;
    else if (/^\d+$/.test(n)) amountCents = Number(n);
  } else if (typeof raw.amount === "number" && Number.isFinite(raw.amount)) {
    amountCents = Math.round(raw.amount * 100);
  }

  return {
    kind,
    amountCents: kind === "IGNORE" ? null : amountCents,
    date: kind === "IGNORE" ? null : raw.date ?? null,
    description: kind === "IGNORE" ? null : raw.description ?? null,
    category: kind === "IGNORE" ? null : raw.category ?? null,
  };
}

function descriptionMatches(expected, predicted) {
  if (!expected || !predicted) return expected === predicted;
  const e = normalize(expected);
  const p = normalize(predicted);
  return p.includes(e) || e.includes(p);
}

export function evaluateCase(fixture, prediction) {
  const expected = fixture.expected;
  const pred = normalizePrediction(prediction);
  if (!pred) {
    return {
      validJson: false,
      kind: false,
      amount: false,
      date: false,
      description: false,
      category: false,
    };
  }
  if (expected.kind === "IGNORE") {
    return {
      validJson: true,
      kind: pred.kind === "IGNORE",
      amount: true,
      date: true,
      description: true,
      category: true,
    };
  }
  if (pred.kind === "IGNORE") {
    return {
      validJson: true,
      kind: false,
      amount: false,
      date: false,
      description: false,
      category: false,
    };
  }
  return {
    validJson: true,
    kind: pred.kind === expected.kind,
    amount: pred.amountCents === expected.amountCents,
    date: pred.date === expected.date,
    description: descriptionMatches(expected.description, pred.description),
    category: normalize(pred.category ?? "") === normalize(expected.category ?? ""),
  };
}

export function summarize(results) {
  const fields = ["kind", "amount", "date", "description", "category"];
  const total = results.length;
  const counts = Object.fromEntries(fields.map((field) => [field, 0]));
  let valid = 0;
  let ignoreTruePositive = 0;
  let ignoreFalsePositive = 0;
  let ignoreFalseNegative = 0;
  let wrongAmountPositive = 0;
  let expectedIgnore = 0;
  for (const item of results) {
    if (item.validJson) valid += 1;
    for (const field of fields) if (item[field]) counts[field] += 1;
    if (item.expectedKind === "IGNORE") {
      expectedIgnore += 1;
      if (item.predKind === "IGNORE") ignoreTruePositive += 1;
      else ignoreFalseNegative += 1;
    } else if (item.predKind === "IGNORE") {
      ignoreFalsePositive += 1;
    } else if (!item.amount) {
      wrongAmountPositive += 1;
    }
  }
  const positiveCount = total - expectedIgnore;
  return {
    total,
    positives: positiveCount,
    negatives: expectedIgnore,
    validJsonRate: valid / total,
    kindAccuracy: counts.kind / total,
    amountAccuracy: counts.amount / total,
    dateAccuracy: counts.date / total,
    descriptionAccuracy: counts.description / total,
    categoryAccuracy: counts.category / total,
    ignoreRecall: expectedIgnore ? ignoreTruePositive / expectedIgnore : null,
    ignoreFalsePositiveRate: expectedIgnore ? ignoreFalseNegative / expectedIgnore : null,
    ignoreFalsePositiveOnPositives: positiveCount ? ignoreFalsePositive / positiveCount : null,
    wrongAmountOnPositives: positiveCount ? wrongAmountPositive / positiveCount : null,
  };
}

export function evaluateAll(fixtures, predictionsByCaseId) {
  const rows = fixtures.map((fixture) => {
    const prediction = predictionsByCaseId[fixture.id];
    const metrics = evaluateCase(fixture, prediction);
    return {
      id: fixture.id,
      expectedKind: fixture.expected.kind,
      predKind:
        prediction?.kind ?? prediction?.type ?? null,
      ...metrics,
    };
  });
  return { summary: summarize(rows), rows };
}
