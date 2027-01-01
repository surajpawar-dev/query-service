package com.suraj.groundly.query.service;

/**
 * What to search for.
 *
 * @param text sent to the vector search
 * @param question one plain question, used for the keyword search and for reranking
 */
public record SearchQuery(String text, String question) {

    static SearchQuery of(String question) {
        return new SearchQuery(question, question);
    }
}
