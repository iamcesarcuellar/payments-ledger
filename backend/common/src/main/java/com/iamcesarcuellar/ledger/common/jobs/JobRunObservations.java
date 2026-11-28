package com.iamcesarcuellar.ledger.common.jobs;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;

/**
 * Tells {@link JobRuns} when a run of a background job ends (ADR 116), from the observation its run already makes: ended
 * without an error, it finished well; with one, it failed. So the jobs need no other change to be part of the health. The
 * jobs are looked up once every bean exists: observations happen while the context starts (the migrations' statements,
 * for instance), and nothing they need may depend on the jobs.
 */
public class JobRunObservations implements ObservationHandler<Observation.Context>, SmartInitializingSingleton {

    private final ObjectProvider<MonitoredJob> monitored;
    private final JobRuns runs;
    private volatile Map<String, String> jobs = Map.of();

    public JobRunObservations(ObjectProvider<MonitoredJob> monitored, JobRuns runs) {
        this.monitored = monitored;
        this.runs = runs;
    }

    @Override
    public void afterSingletonsInstantiated() {
        Map<String, String> known = new HashMap<>();
        for (MonitoredJob job : monitored) {
            for (String observation : job.observations()) {
                known.put(observation, job.name());
            }
        }
        jobs = Map.copyOf(known);
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
        return context != null && context.getName() != null && jobs.containsKey(context.getName());
    }

    @Override
    public void onStop(Observation.Context context) {
        String job = jobs.get(context.getName());
        if (job == null) {
            return;
        }
        if (context.getError() == null) {
            runs.succeeded(job);
        } else {
            runs.failed(job, context.getError());
        }
    }
}
