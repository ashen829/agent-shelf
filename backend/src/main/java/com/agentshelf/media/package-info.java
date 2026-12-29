/**
 * Media module: product photos (ADR 0021). Upload, safe processing in the background, storage
 * behind the {@code FileStorage} port, and links on a separate origin. Products are referenced by
 * ID only. Other modules read ready photos and videos through {@code MediaApi}.
 */
@NullMarked
package com.agentshelf.media;

import org.jspecify.annotations.NullMarked;
