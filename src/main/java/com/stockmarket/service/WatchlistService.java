package com.stockmarket.service;

import com.stockmarket.model.Watchlist;
import com.stockmarket.repository.WatchlistRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class WatchlistService {

    private final WatchlistRepository repository;

    public WatchlistService(WatchlistRepository repository) {
        this.repository = repository;
    }

    public List<Watchlist> getAllWatchlist() {
        return repository.findAll();
    }

    public Optional<Watchlist> getBySymbol(String symbol) {
        return repository.findBySymbol(symbol.toUpperCase());
    }

    @Transactional
    public Watchlist addToWatchlist(Watchlist watchlist) {
        watchlist.setSymbol(watchlist.getSymbol().toUpperCase());
        if (repository.existsBySymbol(watchlist.getSymbol())) {
            throw new IllegalArgumentException(
                    "El símbolo " + watchlist.getSymbol() + " ya está en la lista de seguimiento.");
        }
        return repository.save(watchlist);
    }

    @Transactional
    public Watchlist updateWatchlist(Watchlist watchlist) {
        return repository.save(watchlist);
    }

    @Transactional
    public void deleteFromWatchlist(Long id) {
        repository.deleteById(id);
    }

    @Transactional
    public void deleteBySymbol(String symbol) {
        repository.findBySymbol(symbol.toUpperCase()).ifPresent(repository::delete);
    }
}
