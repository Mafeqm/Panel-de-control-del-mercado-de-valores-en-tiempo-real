package com.stockmarket.model;

import java.math.BigDecimal;

public class StockQuote {
    private String symbol;
    private BigDecimal price;
    private BigDecimal change;
    private String changePercent;

    public StockQuote() {
    }

    public StockQuote(String symbol, BigDecimal price, BigDecimal change, String changePercent) {
        this.symbol = symbol;
        this.price = price;
        this.change = change;
        this.changePercent = changePercent;
    }

    public String getSymbol() {
        return symbol;
    }

    public void setSymbol(String symbol) {
        this.symbol = symbol;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public BigDecimal getChange() {
        return change;
    }

    public void setChange(BigDecimal change) {
        this.change = change;
    }

    public String getChangePercent() {
        return changePercent;
    }

    public void setChangePercent(String changePercent) {
        this.changePercent = changePercent;
    }
}
