package org.codirex.trace.viewer.vm;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;

import org.codirex.trace.viewer.data.LogRepository;

/** Connection status and global actions. */
public class MainViewModel extends ViewModel {

    private final LogRepository repo = LogRepository.get();

    public LiveData<Integer> getConnectedCount() { return repo.connectedCount(); }

    public LiveData<String> getServerError() { return repo.serverError(); }

    /** Per-level and total log counts, see {@link LogRepository#levelCounts()}. */
    public LiveData<int[]> getLevelCounts() { return repo.levelCounts(); }

    public void clearLogs() { repo.clear(); }
}
