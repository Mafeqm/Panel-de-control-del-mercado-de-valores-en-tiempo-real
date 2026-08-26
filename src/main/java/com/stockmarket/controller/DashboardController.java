package com.stockmarket.controller;

import com.stockmarket.model.StockHistory;
import com.stockmarket.model.StockQuote;
import com.stockmarket.model.Watchlist;
import com.stockmarket.model.WatchlistItemModel;
import com.stockmarket.service.AlphaVantageService;
import com.stockmarket.service.WatchlistService;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.HBox;
import org.springframework.stereotype.Controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Controller
public class DashboardController {

    private final WatchlistService watchlistService;
    private final AlphaVantageService alphaVantageService;

    // Elementos del FXML
    @FXML private TextField searchField;
    @FXML private Button searchButton;
    @FXML private TableView<Map<String, String>> searchResultsTable;
    @FXML private TableColumn<Map<String, String>, String> searchSymbolCol;
    @FXML private TableColumn<Map<String, String>, String> searchNameCol;
    @FXML private HBox addWatchlistForm;
    @FXML private TextField targetPriceField;

    @FXML private TableView<WatchlistItemModel> watchlistTable;
    @FXML private TableColumn<WatchlistItemModel, String> symbolCol;
    @FXML private TableColumn<WatchlistItemModel, BigDecimal> priceCol;
    @FXML private TableColumn<WatchlistItemModel, String> changeCol;

    @FXML private Label selectedSymbolLabel;
    @FXML private Label selectedCompanyNameLabel;
    @FXML private Label selectedPriceLabel;
    @FXML private Label selectedChangeLabel;

    @FXML private HBox alertPanel;
    @FXML private Label alertTextLabel;

    @FXML private LineChart<String, Number> stockHistoryChart;
    @FXML private CategoryAxis xAxis;
    @FXML private NumberAxis yAxis;
    @FXML private TextField updateTargetPriceField;

    // Listas observables de JavaFX
    private final ObservableList<WatchlistItemModel> watchlistData = FXCollections.observableArrayList();
    private final ObservableList<Map<String, String>> searchResultsData = FXCollections.observableArrayList();

    // Planificador de actualización en segundo plano (Polling)
    private ScheduledExecutorService pollingExecutor;
    private WatchlistItemModel activeDetailModel;
    private final DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss");

    public DashboardController(WatchlistService watchlistService, AlphaVantageService alphaVantageService) {
        this.watchlistService = watchlistService;
        this.alphaVantageService = alphaVantageService;
    }

    @FXML
    public void initialize() {
        // 1. Configurar columnas de la Watchlist
        symbolCol.setCellValueFactory(new PropertyValueFactory<>("symbol"));
        priceCol.setCellValueFactory(new PropertyValueFactory<>("price"));
        changeCol.setCellValueFactory(new PropertyValueFactory<>("changePercent"));

        // Dar formato visual a las celdas de cambio % (verde si es alza, rojo si es baja)
        changeCol.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(item);
                    if (item.startsWith("-")) {
                        setStyle("-fx-text-fill: #ff0055; -fx-font-weight: bold;"); // Rojo neón
                    } else if (item.startsWith("+")) {
                        setStyle("-fx-text-fill: #00ff87; -fx-font-weight: bold;"); // Verde neón
                    } else {
                        setStyle("-fx-text-fill: white;");
                    }
                }
            }
        });

        // Formato para los precios alineados a la derecha
        priceCol.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(BigDecimal item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(String.format(Locale.US, "$%,.2f", item));
                }
            }
        });

        watchlistTable.setItems(watchlistData);

        // 2. Configurar columnas de búsqueda
        searchSymbolCol.setCellValueFactory(cellData -> new javafx.beans.property.SimpleStringProperty(cellData.getValue().get("symbol")));
        searchNameCol.setCellValueFactory(cellData -> new javafx.beans.property.SimpleStringProperty(cellData.getValue().get("name")));
        searchResultsTable.setItems(searchResultsData);

        // 3. Listener para selección de búsqueda
        searchResultsTable.getSelectionModel().selectedItemProperty().addListener((obs, oldSelection, newSelection) -> {
            if (newSelection != null) {
                addWatchlistForm.setVisible(true);
                addWatchlistForm.setManaged(true);
            } else {
                addWatchlistForm.setVisible(false);
                addWatchlistForm.setManaged(false);
            }
        });

        // 4. Listener para selección en la Watchlist
        watchlistTable.getSelectionModel().selectedItemProperty().addListener((obs, oldSelection, newSelection) -> {
            if (newSelection != null) {
                showStockDetails(newSelection);
            }
        });

        // Cargar datos iniciales
        loadInitialWatchlist();

        // 5. Iniciar programador de actualización en tiempo real (Polling cada 15 segundos)
        startPollingUpdates();
    }

    /**
     * Carga los elementos iniciales guardados en la BD PostgreSQL y obtiene sus cotizaciones del mercado
     */
    private void loadInitialWatchlist() {
        List<Watchlist> dbList = watchlistService.getAllWatchlist();
        
        // Si la base de datos está vacía, agregar registros por defecto para demostración
        if (dbList.isEmpty()) {
            try {
                dbList.add(watchlistService.addToWatchlist(new Watchlist("AAPL", "Apple Inc.", BigDecimal.valueOf(180.00))));
                dbList.add(watchlistService.addToWatchlist(new Watchlist("TSLA", "Tesla Inc.", BigDecimal.valueOf(250.00))));
                dbList.add(watchlistService.addToWatchlist(new Watchlist("GOOGL", "Alphabet Inc.", BigDecimal.valueOf(140.00))));
                dbList.add(watchlistService.addToWatchlist(new Watchlist("MSFT", "Microsoft Corporation", BigDecimal.valueOf(350.00))));
            } catch (Exception e) {
                System.err.println("Database demo insertion failed or items already exist: " + e.getMessage());
            }
        }

        // Recuperar cotización inicial de la red
        for (Watchlist w : dbList) {
            alphaVantageService.getStockQuote(w.getSymbol()).subscribe(quote -> {
                Platform.runLater(() -> {
                    WatchlistItemModel model = new WatchlistItemModel(
                            w.getId(),
                            w.getSymbol(),
                            w.getCompanyName(),
                            quote.getPrice(),
                            quote.getChange().toString(),
                            quote.getChangePercent(),
                            w.getTargetPrice()
                    );
                    watchlistData.add(model);
                });
            });
        }
    }

    /**
     * Tarea periódica para actualizar cotizaciones en segundo plano
     */
    private void startPollingUpdates() {
        pollingExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r);
            thread.setDaemon(true); // Termina al cerrar la aplicación
            return thread;
        });

        pollingExecutor.scheduleAtFixedRate(() -> {
            System.out.println("Polling stock updates...");
            for (WatchlistItemModel model : watchlistData) {
                alphaVantageService.getStockQuote(model.getSymbol()).subscribe(quote -> {
                    Platform.runLater(() -> {
                        model.setPrice(quote.getPrice());
                        model.setChange(quote.getChange().toString());
                        model.setChangePercent(quote.getChangePercent());
                        
                        // Chequear alerta si el precio supera el precio objetivo configurado
                        checkPriceAlert(model);
                        
                        // Si es el stock detallado actualmente en pantalla, actualizarlo
                        if (activeDetailModel != null && activeDetailModel.getSymbol().equals(model.getSymbol())) {
                            updateDetailHeader(model);
                        }
                    });
                });
            }
        }, 15, 15, TimeUnit.SECONDS);
    }

    /**
     * Verifica si el precio actual supera el precio objetivo
     */
    private void checkPriceAlert(WatchlistItemModel model) {
        BigDecimal target = model.getTargetPrice();
        if (target != null && target.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal currentPrice = model.getPrice();
            // Alerta si el precio subió por encima del objetivo o si es una alerta general de cruce
            if (currentPrice.compareTo(target) >= 0) {
                Platform.runLater(() -> {
                    alertTextLabel.setText(String.format("¡ALERTA! %s ha alcanzado su precio objetivo de $%.2f (Precio Actual: $%.2f)",
                            model.getSymbol(), target, currentPrice));
                    alertPanel.setVisible(true);
                    alertPanel.setManaged(true);
                });
            }
        }
    }

    /**
     * Muestra la cotización e historial gráfico de la acción seleccionada
     */
    private void showStockDetails(WatchlistItemModel model) {
        activeDetailModel = model;
        updateDetailHeader(model);

        // Ocultar alerta previa al cambiar de stock
        alertPanel.setVisible(false);
        alertPanel.setManaged(false);

        if (model.getTargetPrice() != null) {
            updateTargetPriceField.setText(model.getTargetPrice().toString());
        } else {
            updateTargetPriceField.clear();
        }

        // Obtener historial y renderizar gráfico
        alphaVantageService.getStockHistory(model.getSymbol()).subscribe(historyList -> {
            Platform.runLater(() -> {
                stockHistoryChart.getData().clear();
                XYChart.Series<String, Number> series = new XYChart.Series<>();
                series.setName(model.getSymbol());

                for (StockHistory item : historyList) {
                    String timeLabel = item.getTimestamp().format(timeFormatter);
                    series.getData().add(new XYChart.Data<>(timeLabel, item.getPrice()));
                }

                stockHistoryChart.getData().add(series);
            });
        });
    }

    private void updateDetailHeader(WatchlistItemModel model) {
        selectedSymbolLabel.setText(model.getSymbol());
        selectedCompanyNameLabel.setText(model.getCompanyName());
        selectedPriceLabel.setText(String.format(Locale.US, "$%,.2f", model.getPrice()));
        selectedChangeLabel.setText(model.getChangePercent());

        if (model.getChangePercent().startsWith("-")) {
            selectedChangeLabel.setStyle("-fx-text-fill: #ff0055;"); // Rosado/Rojo
            selectedPriceLabel.setStyle("-fx-text-fill: #ff0055;");
        } else {
            selectedChangeLabel.setStyle("-fx-text-fill: #00ff87;"); // Verde
            selectedPriceLabel.setStyle("-fx-text-fill: #00ff87;");
        }
    }

    /**
     * Manejador de búsqueda de acciones de la API de Alpha Vantage
     */
    @FXML
    public void handleSearch(ActionEvent event) {
        String query = searchField.getText();
        if (query == null || query.trim().isEmpty()) return;

        searchButton.setDisable(true);
        alphaVantageService.searchStocks(query).subscribe(results -> {
            Platform.runLater(() -> {
                searchResultsData.clear();
                searchResultsData.addAll(results);
                searchResultsTable.setVisible(true);
                searchResultsTable.setManaged(true);
                searchButton.setDisable(false);
            });
        }, error -> {
            Platform.runLater(() -> searchButton.setDisable(false));
        });
    }

    /**
     * Agrega el stock seleccionado de la búsqueda a la Watchlist en la BD y en la UI
     */
    @FXML
    public void handleAddToWatchlist(ActionEvent event) {
        Map<String, String> selectedMatch = searchResultsTable.getSelectionModel().getSelectedItem();
        if (selectedMatch == null) return;

        String symbol = selectedMatch.get("symbol");
        String name = selectedMatch.get("name");
        
        BigDecimal targetPrice = null;
        String ipPrice = targetPriceField.getText();
        if (ipPrice != null && !ipPrice.trim().isEmpty()) {
            try {
                targetPrice = new BigDecimal(ipPrice.trim());
            } catch (NumberFormatException e) {
                showAlert("Formato numérico inválido", "El precio objetivo debe ser un número decimal válido.");
                return;
            }
        }

        // Validar si ya existe
        final String finalSymbol = symbol;
        boolean exists = watchlistData.stream().anyMatch(w -> w.getSymbol().equalsIgnoreCase(finalSymbol));
        if (exists) {
            showAlert("Elemento Duplicado", "La acción " + symbol + " ya está en tu lista de seguimiento.");
            return;
        }

        Watchlist newItem = new Watchlist(symbol, name, targetPrice);
        try {
            Watchlist saved = watchlistService.addToWatchlist(newItem);
            
            // Consultar cotización actual para agregarlo a la tabla
            alphaVantageService.getStockQuote(symbol).subscribe(quote -> {
                Platform.runLater(() -> {
                    WatchlistItemModel newModel = new WatchlistItemModel(
                            saved.getId(),
                            saved.getSymbol(),
                            saved.getCompanyName(),
                            quote.getPrice(),
                            quote.getChange().toString(),
                            quote.getChangePercent(),
                            saved.getTargetPrice()
                    );
                    watchlistData.add(newModel);
                    
                    // Resetear formulario
                    searchField.clear();
                    targetPriceField.clear();
                    searchResultsData.clear();
                    searchResultsTable.setVisible(false);
                    searchResultsTable.setManaged(false);
                    addWatchlistForm.setVisible(false);
                    addWatchlistForm.setManaged(false);
                });
            });
        } catch (Exception e) {
            showAlert("Error al guardar", e.getMessage());
        }
    }

    /**
     * Elimina el elemento seleccionado tanto de la BD como de la UI
     */
    @FXML
    public void handleRemoveSelected(ActionEvent event) {
        WatchlistItemModel selected = watchlistTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showAlert("No hay selección", "Por favor selecciona una acción de la watchlist para eliminar.");
            return;
        }

        try {
            watchlistService.deleteFromWatchlist(selected.getId());
            watchlistData.remove(selected);
            
            if (activeDetailModel != null && activeDetailModel.getSymbol().equals(selected.getSymbol())) {
                activeDetailModel = null;
                selectedSymbolLabel.setText("Selecciona una Acción");
                selectedCompanyNameLabel.setText("Haz doble click en la tabla de la izquierda para ver detalles");
                selectedPriceLabel.setText("$0.00");
                selectedChangeLabel.setText("0.00%");
                selectedChangeLabel.setStyle("-fx-text-fill: white;");
                selectedPriceLabel.setStyle("-fx-text-fill: white;");
                stockHistoryChart.getData().clear();
            }
        } catch (Exception e) {
            showAlert("Error al eliminar", "No se pudo eliminar el registro: " + e.getMessage());
        }
    }

    /**
     * Actualiza el valor objetivo del stock detallado para recibir alertas visuales
     */
    @FXML
    public void handleUpdateTargetPrice(ActionEvent event) {
        if (activeDetailModel == null) {
            showAlert("Sin selección", "Primero selecciona una acción de tu watchlist.");
            return;
        }

        String input = updateTargetPriceField.getText();
        BigDecimal newTarget = null;
        if (input != null && !input.trim().isEmpty()) {
            try {
                newTarget = new BigDecimal(input.trim());
            } catch (NumberFormatException e) {
                showAlert("Formato numérico inválido", "El precio objetivo debe ser un número decimal válido.");
                return;
            }
        }

        final BigDecimal targetToSave = newTarget;
        try {
            // Actualizar en base de datos
            watchlistService.getBySymbol(activeDetailModel.getSymbol()).ifPresent(w -> {
                w.setTargetPrice(targetToSave);
                watchlistService.updateWatchlist(w);
            });

            // Actualizar en memoria
            activeDetailModel.setTargetPrice(newTarget);
            showAlert("Límite Actualizado", "Precio objetivo para " + activeDetailModel.getSymbol() + " configurado con éxito.");
        } catch (Exception e) {
            showAlert("Error al actualizar", e.getMessage());
        }
    }

    @FXML
    public void handleClearAlert(ActionEvent event) {
        alertPanel.setVisible(false);
        alertPanel.setManaged(false);
    }

    private void showAlert(String title, String content) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(content);
        alert.showAndWait();
    }
}
