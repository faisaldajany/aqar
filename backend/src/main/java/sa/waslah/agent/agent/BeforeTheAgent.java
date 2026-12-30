package sa.waslah.agent.agent;

import org.springframework.core.annotation.Order;

/**
 * Something that may settle a message before the AI sees it. To add one, write a component with its place in
 * {@link Order}: the first that says true ends the turn, and it has then said and recorded all there is.
 */
interface BeforeTheAgent {

    boolean settles(Incoming in);
}
