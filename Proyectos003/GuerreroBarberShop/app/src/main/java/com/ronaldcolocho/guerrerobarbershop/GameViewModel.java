package com.ronaldcolocho.guerrerobarbershop;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.ronaldcolocho.guerrerobarbershop.GameModels.Level;
import com.ronaldcolocho.guerrerobarbershop.GameModels.LoyaltySettings;
import com.ronaldcolocho.guerrerobarbershop.GameModels.PointsHistory;
import com.ronaldcolocho.guerrerobarbershop.GameModels.RankingEntry;
import com.ronaldcolocho.guerrerobarbershop.GameModels.Reward;
import com.ronaldcolocho.guerrerobarbershop.GameModels.UserPoints;
import com.ronaldcolocho.guerrerobarbershop.GameModels.Visit;

import java.util.List;

/**
 * ViewModel for the GAME loyalty system.
 * Holds UI state via LiveData, exposes business logic for levels and points.
 */
public final class GameViewModel extends ViewModel {

    private final GameRepository repo;

    private final MutableLiveData<List<Level>> levels = new MutableLiveData<>();
    private final MutableLiveData<UserPoints> userPoints = new MutableLiveData<>();
    private final MutableLiveData<List<PointsHistory>> pointsHistory = new MutableLiveData<>();
    private final MutableLiveData<List<Visit>> visitHistory = new MutableLiveData<>();
    private final MutableLiveData<LoyaltySettings> settings = new MutableLiveData<>();
    private final MutableLiveData<List<RankingEntry>> ranking = new MutableLiveData<>();
    private final MutableLiveData<List<Reward>> rewards = new MutableLiveData<>();
    private final MutableLiveData<Boolean> hasVisitedToday = new MutableLiveData<>(false);

    // Derived state
    private final MutableLiveData<Level> currentLevel = new MutableLiveData<>();
    private final MutableLiveData<Level> nextLevel = new MutableLiveData<>();
    private final MutableLiveData<Integer> progressToNext = new MutableLiveData<>(0);
    private final MutableLiveData<String> progressMessage = new MutableLiveData<>("");

    private boolean loaded = false;

    public GameViewModel() {
        this.repo = new GameRepository();
    }

    /** Load all data once. */
    public void load() {
        if (loaded) return;
        loaded = true;

        repo.getLevels().observeForever(list -> {
            levels.setValue(list);
            recalculateLevel();
        });
        repo.getUserPoints().observeForever(up -> {
            userPoints.setValue(up);
            recalculateLevel();
        });
        repo.getPointsHistory().observeForever(list -> pointsHistory.setValue(list));
        repo.getVisitHistory().observeForever(list -> visitHistory.setValue(list));
        repo.getLoyaltySettings().observeForever(s -> settings.setValue(s));
        repo.getRanking().observeForever(list -> ranking.setValue(list));
        repo.getRewards().observeForever(list -> rewards.setValue(list));
        repo.hasVisitedToday().observeForever(b -> hasVisitedToday.setValue(b));
    }

    /** Recalculate current level, next level, and progress based on points. */
    private void recalculateLevel() {
        List<Level> levelList = levels.getValue();
        UserPoints up = userPoints.getValue();
        if (levelList == null || levelList.isEmpty() || up == null) return;

        int puntos = up.puntos;
        Level current = null;
        Level next = null;

        for (Level l : levelList) {
            if (l.contains(puntos)) {
                current = l;
            }
            if (next == null && l.rangoMin > puntos) {
                next = l;
                break;
            }
        }

        // If we passed all levels, the last one is current
        if (current == null && !levelList.isEmpty()) {
            current = levelList.get(levelList.size() - 1);
        }

        currentLevel.setValue(current);
        nextLevel.setValue(next);

        // Progress percentage and message
        if (next != null && current != null) {
            int range = next.rangoMin - current.rangoMin;
            int progress = puntos - current.rangoMin;
            int pct = range > 0 ? (int) (((float) progress / range) * 100) : 0;
            progressToNext.setValue(Math.min(100, Math.max(0, pct)));

            int faltan = next.rangoMin - puntos;
            progressMessage.setValue("Te faltan " + faltan + " puntos para alcanzar Nivel " + next.nombre);
        } else if (current != null) {
            progressToNext.setValue(100);
            progressMessage.setValue("¡Has alcanzado el nivel máximo: " + current.nombre + "!");
        }
    }

    // ── Getters ────────────────────────────────────────

    public LiveData<List<Level>> getLevels() { return levels; }
    public LiveData<UserPoints> getUserPoints() { return userPoints; }
    public LiveData<List<PointsHistory>> getPointsHistory() { return pointsHistory; }
    public LiveData<List<Visit>> getVisitHistory() { return visitHistory; }
    public LiveData<LoyaltySettings> getSettings() { return settings; }
    public LiveData<List<RankingEntry>> getRanking() { return ranking; }
    public LiveData<List<Reward>> getRewards() { return rewards; }
    public LiveData<Boolean> getHasVisitedToday() { return hasVisitedToday; }
    public LiveData<Level> getCurrentLevel() { return currentLevel; }
    public LiveData<Level> getNextLevel() { return nextLevel; }
    public LiveData<Integer> getProgressToNext() { return progressToNext; }
    public LiveData<String> getProgressMessage() { return progressMessage; }
}