package art.galushko.kotlin.spring.boot4.rest.assured

import org.springframework.boot.SpringApplication
import org.springframework.boot.autoconfigure.SpringBootApplication

@SpringBootApplication
open class UsersOrdersApplication

fun main(args: Array<String>) {
    SpringApplication.run(UsersOrdersApplication::class.java, *args)
}
