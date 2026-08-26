package com.stockmarket.model;

import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import java.math.BigDecimal;

public class WatchlistItemModel {
    private final Long id;
    private final SimpleStringProperty symbol;
    private final SimpleStringProperty companyName;
    private final SimpleObjectProperty<BigDecimal> price;
    private final SimpleStringProperty change;
    private final SimpleStringProperty changePercent;
    private final SimpleObjectProperty<BigDecimal> targetPrice;

    public WatchlistItemModel(Long id, String symbol, String companyName, BigDecimal price, String change,
            String changePercent, BigDecimal targetPrice) {
        this.id = id;
        this.symbol = new SimpleStringProperty(symbol);
        this.companyName = new SimpleStringProperty(companyName);
        this.price = new SimpleObjectProperty<>(price);
        this.change = new SimpleStringProperty(change);
        this.changePercent = new SimpleStringProperty(changePercent);
        this.targetPrice = new SimpleObjectProperty<>(targetPrice);
    }

    public Long getId() {
        return id;
    }

    public String getSymbol() {
        return symbol.get();
    }

    public SimpleStringProperty symbolProperty() {
        return symbol;
    }

    public String getCompanyName() {
        return companyName.get();
    }

    public SimpleStringProperty companyNameProperty() {
        return companyName;
    }

    public BigDecimal getPrice() {
        return price.get();
    }

    public SimpleObjectProperty<BigDecimal> priceProperty() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price.set(price);
    }

    public String getChange() {
        return change.get();
    }

    public SimpleStringProperty changeProperty() {
        return change;
    }

    public void setChange(String change) {
        this.change.set(change);
    }

    public String getChangePercent() {
        return changePercent.get();
    }

    public SimpleStringProperty changePercentProperty() {
        return changePercent;
    }

    public void setChangePercent(String changePercent) {
        this.changePercent.set(changePercent);
    }

    public BigDecimal getTargetPrice() {
        return targetPrice.get();
    }

    public SimpleObjectProperty<BigDecimal> targetPriceProperty() {
        return targetPrice;
    }

    public void setTargetPrice(BigDecimal targetPrice) {
        this.targetPrice.set(targetPrice);
    }
}
