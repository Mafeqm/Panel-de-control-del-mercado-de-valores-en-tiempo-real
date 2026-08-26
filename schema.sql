-- Script para la creación de la base de datos de la Watchlist del Mercado de Valores
-- Compatible con PostgreSQL y MySQL (con ajustes mínimos en tipos de datos)

CREATE TABLE IF NOT EXISTS watchlist (
    id SERIAL PRIMARY KEY,
    symbol VARCHAR(10) NOT NULL UNIQUE,
    company_name VARCHAR(100),
    target_price DECIMAL(10, 2),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Índice para optimizar búsquedas frecuentes por símbolo
CREATE INDEX IF NOT EXISTS idx_watchlist_symbol ON watchlist(symbol);
