package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Set;
import sa.waslah.agent.llm.Llm;

/** What the marketer's assistant can do, as the model is told. */
public final class AssistantTools {

    static final String VIEWINGS = "my_viewings", RESULT = "viewing_result", CUSTOMERS = "my_customers", FIND = "find_listings",
            STATUS = "set_listing_status", PRICE = "set_price", ADD = "add_listing", PHOTOS = "add_photos";

    /** These change something, so saying it was done without calling one is not true. */
    public static final Set<String> CHANGES = Set.of(RESULT, STATUS, PRICE, ADD, PHOTOS);

    private AssistantTools() {
    }

    public static List<Llm.Tool> specs(ObjectMapper json) {
        return List.of(
                AgentTools.tool(json, VIEWINGS, "The marketer's viewings on a day, in order, with the customer's phone, a map link and whether they said they are coming.", """
                        {"type":"object","properties":{
                          "when":{"type":"string","enum":["TODAY","TOMORROW","WEEK"],"description":"WEEK: the next 7 days"}},"required":["when"]}"""),
                AgentTools.tool(json, RESULT, "Write down how a viewing went. Get booking_id from my_viewings.", """
                        {"type":"object","properties":{
                          "booking_id":{"type":"string"},
                          "result":{"type":"string","enum":["CAME","NO_SHOW"]}},"required":["booking_id","result"]}"""),
                AgentTools.tool(json, CUSTOMERS, "Customers handed to this marketer who are still waiting for them: name, phone, what they need.", """
                        {"type":"object","properties":{}}"""),
                AgentTools.tool(json, FIND, "The marketer's own listings that match these words, whatever their status. Always call it before changing a listing, "
                        + "to get its id. Several may match: then ask which one.", """
                        {"type":"object","properties":{
                          "words":{"type":"string","description":"Type and district only, e.g. فيلا الملقا. Omit to see the newest."}}}"""),
                AgentTools.tool(json, STATUS, "Take a listing off the market or put it back: SOLD for sold or rented, HIDDEN to stop showing it for now, ACTIVE to show it again.", """
                        {"type":"object","properties":{
                          "listing_id":{"type":"string","description":"An id returned by find_listings"},
                          "status":{"type":"string","enum":["SOLD","HIDDEN","ACTIVE"]}},"required":["listing_id","status"]}"""),
                AgentTools.tool(json, PRICE, "Change a listing's price.", """
                        {"type":"object","properties":{
                          "listing_id":{"type":"string","description":"An id returned by find_listings"},
                          "price":{"type":"number","description":"SAR as a full number. People leave out ألف: مليون وثمانمية = 1800000, مليون وثمانمية وخمسين = 1850000, ثمانمية وخمسين = 850000"},
                          "sure":{"type":"boolean","description":"true only after the tool said the price is far from the current one and the marketer confirmed it"}},
                         "required":["listing_id","price"]}"""),
                AgentTools.tool(json, ADD, "Add a property to the office, with the photos sent in this chat. Call it only once every required value was given by the marketer; while the license number or its end date is missing, ask for them instead of calling it.", """
                        {"type":"object","properties":{
                          "property_type":{"type":"string","description":"فيلا، شقة، أرض، دور، عمارة، محل"},
                          "district":{"type":"string"},
                          "purpose":{"type":"string","enum":["SALE","RENT"],"description":"Only when they said بيع or إيجار"},
                          "price":{"type":"number","description":"SAR as a full number; for RENT, a year"},
                          "price_type":{"type":"string","enum":["FIXED","BID","FINAL"],"description":"BID for على السوم, FINAL for الحد. Omit otherwise."},
                          "area_sqm":{"type":"number"},
                          "rooms":{"type":"integer"},
                          "ad_license":{"type":"string","description":"رقم ترخيص الإعلان: 10 digits starting with 7"},
                          "license_expiry":{"type":"string","description":"As they wrote it, e.g. 2027-03-15 or 15/3/2027 or a Hijri date"},
                          "details":{"type":"string","description":"Anything else they said about it, in Arabic"}},
                         "required":["property_type","district","purpose","price","ad_license","license_expiry"]}"""),
                AgentTools.tool(json, PHOTOS, "Put the photos the marketer just sent in this chat on a listing that exists.", """
                        {"type":"object","properties":{
                          "listing_id":{"type":"string","description":"An id returned by find_listings"}},"required":["listing_id"]}"""));
    }
}
