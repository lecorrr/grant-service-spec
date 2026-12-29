package lab.grants.process;

import lab.grants.cases.ApplicationProcess;
import lab.grants.cases.NewApplication;
import org.operaton.bpm.engine.RuntimeService;
import org.operaton.bpm.engine.variable.Variables;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** An application's number is the business key of its process: this is how both find each other, and how people do. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class OperatonProcess implements ApplicationProcess {
    private final RuntimeService runtime;

    OperatonProcess(RuntimeService runtime) {
        this.runtime = runtime;
    }

    @Override
    public void submitted(NewApplication application) {
        runtime.createMessageCorrelation("application-submitted")
                .setVariable(Vars.NEW_APPLICATION, Variables.untypedValue(application, true))
                .correlateStartMessage();
    }
}
