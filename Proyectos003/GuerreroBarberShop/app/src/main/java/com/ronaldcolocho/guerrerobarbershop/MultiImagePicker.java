package com.ronaldcolocho.guerrerobarbershop;

import android.net.Uri;

import java.util.List;

/**
 * Simple callback interface for multi-image selection.
 * Implementation should use ActivityResultContracts.GetMultipleContents.
 */
public interface MultiImagePicker {
    void onImagesSelected(List<Uri> uris);
}