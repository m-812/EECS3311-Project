package recipeagent;

public class RefusalException extends RuntimeException {
    private String replyText;

    public RefusalException(String replyText) {
        super("The AI declined to answer this request.");
        this.replyText = replyText;
    }

    public String getReplyText() {
        return replyText;
    }
}
