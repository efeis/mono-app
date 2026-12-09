package com.example.mono_backend.dto;

// POST REQUEST DTO
// data transfer object for incoming post creation requests.
// the author is taken from the bearer token, not from the body.
public class PostRequest {
    private String content;  // post content

    // getters and setters
    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}
