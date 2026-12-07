package com.xabber.android.data.message;

/** A linked reply sent together with newly uploaded files. */
public record AttachmentReply(String id, String to, String caption) {}
