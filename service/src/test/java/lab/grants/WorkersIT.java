package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.config.ScheduledTaskHolder;

class WorkersIT extends FullService {
    @Autowired
    ScheduledTaskHolder workers;

    @Value("${spring.task.scheduling.pool.size}")
    int threads;

    /** One that waits for a silent neighbour would otherwise hold up the others. */
    @Test
    void everyWorkerHasAThread() {
        assertThat(workers.getScheduledTasks()).hasSize(threads);
    }
}
