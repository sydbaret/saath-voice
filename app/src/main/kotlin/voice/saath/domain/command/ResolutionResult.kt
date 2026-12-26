package voice.saath.domain.command
import `in`.saath.voice.contact.Contact
public class ResolutionResult(
    public val matches: java.util.ArrayList<Contact>,
    public val statusMessage: String,
    public val needsUserSelection: Boolean,
    public val needsTeach: Boolean,
    public val needsClarification: Boolean
)
