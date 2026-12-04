package cl.duoc.sportmedics.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI sportmedicsOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Sportmedics Gestión API")
                        .version("v1")
                        .description("API REST administrativa para gestión de alumnos, planes, membresías, pagos, pases diarios, gastos y dashboard de Sportmedics."));
    }
}
