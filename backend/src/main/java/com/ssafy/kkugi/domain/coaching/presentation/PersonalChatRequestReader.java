package com.ssafy.kkugi.domain.coaching.presentation;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

final class PersonalChatRequestReader extends ValueDeserializer<PersonalChatRequest> {
    @Override
    public PersonalChatRequest deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.isExpectedStartObjectToken())
            return context.reportInputMismatch(
                    PersonalChatRequest.class, "Expected question object");
        String question = null;
        String previous = null;
        boolean hasPrevious = false;
        while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
            String name = parser.currentName();
            JsonToken value = parser.nextToken();
            if ("question".equals(name) && question == null && value == JsonToken.VALUE_STRING) {
                question = parser.getString();
            } else if ("previousQuestion".equals(name)
                    && !hasPrevious
                    && (value == JsonToken.VALUE_STRING || value == JsonToken.VALUE_NULL)) {
                hasPrevious = true;
                previous = value == JsonToken.VALUE_NULL ? null : parser.getString();
            } else {
                return context.reportInputMismatch(
                        PersonalChatRequest.class, "Invalid question field");
            }
        }
        if (parser.currentToken() != JsonToken.END_OBJECT || question == null)
            return context.reportInputMismatch(PersonalChatRequest.class, "Expected question");
        return new PersonalChatRequest(question, previous);
    }
}
