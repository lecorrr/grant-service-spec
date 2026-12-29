package lab.grants.cases;

import lab.grants.rules.Money;

/** How much the programme pays, and why this much. The rules are in grant-amount.dmn. */
public record Calculation(Money price, int sharePercent, Money cap, Money amount) {}
