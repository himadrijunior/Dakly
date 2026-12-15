package cfd.invokeil.mail.core.files

import androidx.core.content.FileProvider

/**
 * ContentProvider for sharing/opening downloaded attachments with external
 * apps without granting them broad storage access (screen 16).
 */
class AttachmentFileProvider : FileProvider()
