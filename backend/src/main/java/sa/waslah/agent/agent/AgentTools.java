package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Set;
import sa.waslah.agent.llm.Llm;

/**
 * The actions the agent can take. The production implementation reads and writes the office's
 * data ({@link AgentToolbox}); the eval harness uses an in-memory fixture with the same rules.
 */
public interface AgentTools {

    String SEARCH = "search_listings";
    String SAVE_LEAD = "save_lead";
    String GET_SLOTS = "get_viewing_slots";
    String BOOK = "book_viewing";
    String CANCEL = "cancel_viewing";
    String HANDOFF = "handoff_to_marketer";
    String SEND_CARD = "send_listing_card";
    String OFFER = "save_property_offer";
    String BID = "place_bid";
    String INSTALLMENT = "estimate_installment";
    String SHORTLIST = "share_shortlist";
    String MAINTENANCE = "report_maintenance";

    /** Executes one tool call and returns a JSON object for the model. Never throws for bad input. */
    JsonNode call(String name, JsonNode args);

    /** Ad license numbers returned by search in this run; the reply guard allows only these. */
    List<String> licensesSeen();

    /** True once this run handed the conversation to a human. */
    boolean handedOff();

    /** Tools this office does not use: the model is not told of them. */
    default Set<String> off() {
        return Set.of();
    }

    static List<Llm.Tool> specs(ObjectMapper json) {
        return List.of(
                tool(json, SEARCH,
                        "Search this office's available listings. Returns at most 3 with their ad license number and expiry. "
                                + "If nothing matches exactly it returns nearby districts or slightly-over-budget listings instead; "
                                + "the 'match' field says which (EXACT, NEARBY, ABOVE_BUDGET, NONE) and 'note' says how to present them. "
                                + "price_type says what price_sar is: FIXED an asking price, BID the bid reached so far (على السوم), FINAL the owner's last price (الحد). "
                                + "Only listings returned here may be mentioned to the customer.",
                        """
                        {"type":"object","properties":{
                          "purpose":{"type":"string","enum":["SALE","RENT"],"description":"SALE for buying, RENT for renting. Omit unless the customer said which; never assume."},
                          "property_type":{"type":"string","description":"e.g. فيلا، شقة، أرض، دور، عمارة، محل"},
                          "districts":{"type":"string","description":"One or more Riyadh districts in Arabic, comma separated, e.g. النرجس، الملقا. Omit when the customer named only a part of the city."},
                          "area":{"type":"string","enum":["NORTH","SOUTH","EAST","WEST","CENTER"],"description":"Part of Riyadh when the customer says e.g. شمال الرياض / الشمال / شرق الرياض. Searches all its districts."},
                          "max_price":{"type":"number","description":"Maximum price in SAR as a full number (1500000, not 1.5). For RENT it is the annual rent: multiply a monthly amount by 12."},
                          "min_price":{"type":"number","description":"Minimum price in SAR, only when the customer gave a range (بين 40 و 60 ألف)."},
                          "min_rooms":{"type":"integer","description":"Minimum bedrooms"},
                          "min_area_sqm":{"type":"number","description":"Minimum area in square metres"},
                          "ad_license":{"type":"string","description":"The ad license number (10 digits starting with 7) when the customer wrote one. Finds that exact listing. license_found says whether it is one of the office's; if not, the results are what matches the rest of the search."}}}"""),
                tool(json, SAVE_LEAD,
                        "Save what you learned about the customer's need. Call it whenever you learn something new; send only known fields.",
                        """
                        {"type":"object","properties":{
                          "customer_name":{"type":"string"},
                          "purpose":{"type":"string","enum":["SALE","RENT"]},
                          "property_type":{"type":"string"},
                          "districts":{"type":"string","description":"One or more districts, comma separated"},
                          "budget_min":{"type":"number"},
                          "budget_max":{"type":"number"},
                          "payment":{"type":"string","enum":["CASH","FINANCE","INSTALLMENTS","UNKNOWN"]},
                          "timeline":{"type":"string","description":"When they need it, in the customer's words"},
                          "notes":{"type":"string"}}}"""),
                tool(json, GET_SLOTS,
                        "Free viewing times for a listing returned by search. WITH_MARKETER = a marketer shows it; "
                                + "SELF_VISIT = the customer visits alone (vacant listings, office rules apply). "
                                + "Returns up to 6 slots with an exact 'start' to pass to book_viewing.",
                        """
                        {"type":"object","properties":{
                          "listing_id":{"type":"string"},
                          "mode":{"type":"string","enum":["WITH_MARKETER","SELF_VISIT"]},
                          "date":{"type":"string","description":"Optional day the customer asked for, YYYY-MM-DD (Riyadh)"}},
                         "required":["listing_id","mode"]}"""),
                tool(json, BOOK,
                        "Book a viewing at one of the slots returned by get_viewing_slots, after the customer chose it. "
                                + "The customer receives the office's confirmation message automatically.",
                        """
                        {"type":"object","properties":{
                          "listing_id":{"type":"string"},
                          "start":{"type":"string","description":"The exact 'start' value of the chosen slot"},
                          "mode":{"type":"string","enum":["WITH_MARKETER","SELF_VISIT"]},
                          "customer_name":{"type":"string"}},
                         "required":["listing_id","start","mode"]}"""),
                tool(json, CANCEL,
                        "Cancel the customer's upcoming viewing when they ask to cancel or change it (then offer new slots).",
                        """
                        {"type":"object","properties":{
                          "booking_id":{"type":"string","description":"Optional; the customer's only upcoming booking is used if omitted"}}}"""),
                tool(json, SEND_CARD,
                        "Send the customer the listing's map pin and up to 3 photos on WhatsApp, and get its video/tour link. "
                                + "Use when the customer shows interest in a specific listing, or asks for photos or the location.",
                        """
                        {"type":"object","properties":{
                          "listing_id":{"type":"string","description":"An id returned by search_listings"}},
                         "required":["listing_id"]}"""),
                tool(json, OFFER,
                        "Write down a property the customer OWNS and wants the office to sell or rent out for them. Never use it for "
                                + "someone looking for a property. Call it as soon as they say so and again with each new detail; "
                                + "returns what is still missing.",
                        """
                        {"type":"object","properties":{
                          "purpose":{"type":"string","enum":["SALE","RENT"],"description":"SALE: they want to sell it. RENT: they want to rent it out."},
                          "property_type":{"type":"string"},
                          "district":{"type":"string"},
                          "price":{"type":"number","description":"What they ask for, in SAR as a full number; for RENT, a year"},
                          "price_type":{"type":"string","enum":["FIXED","BID","FINAL"],"description":"BID when they say it is على السوم (price is then the bid reached, if they said it). FINAL when they say it is the الحد. FIXED for an ordinary asking price. Omit when they did not say."},
                          "area_sqm":{"type":"number"},
                          "rooms":{"type":"integer"},
                          "owner_name":{"type":"string"},
                          "details":{"type":"string","description":"Anything else they said about it, in Arabic"}}}"""),
                tool(json, BID,
                        "Write down the customer's bid (سومة) on a listing whose price_type is BID. The office decides on it and the customer "
                                + "hears here; until then it is not accepted. Call it only when the customer named an amount they offer "
                                + "(أسومها بمليون وتسعمية), not when they only ask what the bid is. It refuses a bid that is not above the current one.",
                        """
                        {"type":"object","properties":{
                          "listing_id":{"type":"string","description":"An id returned by search_listings"},
                          "amount":{"type":"number","description":"The bid in SAR as a full number: مليون وتسعمية = 1900000"}},
                         "required":["listing_id","amount"]}"""),
                tool(json, INSTALLMENT,
                        "About how much a month a listing for SALE would cost with bank financing, on the office's own assumptions. Call it when the customer asks "
                                + "about the monthly instalment (كم القسط؟). It is an estimate, not an offer.",
                        """
                        {"type":"object","properties":{
                          "listing_id":{"type":"string","description":"An id returned by search_listings"},
                          "down_payment":{"type":"number","description":"What they said they can pay first, in SAR. Omit when they did not say."},
                          "years":{"type":"integer","description":"The years they asked for. Omit when they did not say."}},
                         "required":["listing_id"]}"""),
                tool(json, SHORTLIST,
                        "One link with the properties the customer is choosing between, for their family to open and say what they like. Call it when the customer says they will "
                                + "ask their wife, husband or family (بشاور أهلي), or wants the properties in one link. Called without ids it returns what the family said so far.",
                        """
                        {"type":"object","properties":{
                          "listing_ids":{"type":"array","items":{"type":"string"},"description":"2 to 5 ids returned by search_listings; omit to see what the family said"}}}"""),
                tool(json, MAINTENANCE,
                        "Write down something broken in the home this tenant rents through the office. Call it once they said what is wrong; the office gets it and follows it up.",
                        """
                        {"type":"object","properties":{
                          "details":{"type":"string","description":"What is broken and where, in Arabic, in the tenant's words"},
                          "home":{"type":"string","description":"Which home, as it is named to you, when they rent more than one"},
                          "urgent":{"type":"boolean","description":"true when it cannot wait: water leaking, no electricity, no cooling in summer, a door that does not lock"}},
                         "required":["details"]}"""),
                tool(json, HANDOFF,
                        "Hand the conversation to a human marketer. Use for price negotiation (a bid on a BID listing is not one: use place_bid), discounts, payment plans, contracts, "
                                + "legal or financing questions, complaints, anything you cannot answer from the tools, "
                                + "or when the customer asks for a person.",
                        """
                        {"type":"object","properties":{
                          "reason":{"type":"string","enum":["NEGOTIATION","CUSTOMER_ASKED","OUT_OF_SCOPE","COMPLAINT","SERIOUS_BUYER","OTHER"]},
                          "summary":{"type":"string","description":"Three short lines in Arabic for the marketer: need, budget and payment, next step"}},
                         "required":["reason","summary"]}"""));
    }

    static Llm.Tool tool(ObjectMapper json, String name, String description, String schema) {
        try {
            return new Llm.Tool(name, description, (ObjectNode) json.readTree(schema));
        } catch (Exception e) {
            throw new IllegalStateException("Bad tool schema for " + name, e);
        }
    }
}
