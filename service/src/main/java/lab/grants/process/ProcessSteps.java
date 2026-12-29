package lab.grants.process;

import lab.grants.cases.Application;
import lab.grants.cases.CaseSteps;
import lab.grants.cases.NewApplication;
import org.operaton.bpm.engine.delegate.JavaDelegate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The process calls its steps by the names of these beans, for example ${registerApplication}. */
@Configuration(proxyBeanMethods = false)
class ProcessSteps {
    @Bean
    JavaDelegate registerApplication(CaseSteps steps) {
        return execution -> {
            NewApplication submitted = (NewApplication) execution.getVariable(Vars.NEW_APPLICATION);
            Application application = steps.register(submitted);
            execution.setProcessBusinessKey(application.number());
            execution.setVariables(Vars.of(
                    application,
                    submitted.submission().building().floors(),
                    submitted.submission().price()));
        };
    }
}
