
impl EntityClient {
    // EntityRestClient.ts:690-720 with the instance's path: an element ID, or a list and element ID.
    pub async fn velin_patch_path(&self, type_ref: &TypeRef, path: String,
        patch: crate::entities::generated::sys::PatchList) -> Result<(), ApiCallError> {
        use crate::entities::generated::sys::PatchList;
        use crate::entities::Entity;
        let invalid = || ApiCallError::internal("Invalid entity patch".into());
        if path.is_empty() || path.split('/').any(|part| part.is_empty() || !part.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')) {
            return Err(invalid());
        }
        let model = self.resolve_client_type_ref(type_ref)?;
        let patch_model = self.resolve_client_type_ref(&PatchList::type_ref())?;
        let parsed = crate::instance_mapper::InstanceMapper::new(self.type_model_provider.clone())
            .serialize_entity(patch).map_err(|_| invalid())?;
        let raw = self.json_serializer.serialize(&PatchList::type_ref(), parsed)?;
        let body = serde_json::to_vec(&raw).map_err(|_| invalid())?;
        let mut headers = self.auth_headers_provider.provide_headers(model.version);
        // EntityRestClient.ts:852-855 sends dv only for a type that depends on the sys model.
        if model.associations.values().any(|a| a.dependency == Some(crate::metamodel::AppName::Sys)) {
            headers.insert("dv".into(), patch_model.version.to_string());
        }
        headers.insert("Content-Type".into(), "application/json".into());
        let url = format!("{}/rest/{}/{}/{}", self.base_url, type_ref.app, model.name.to_lowercase(), path);
        let response = self.rest_client.request_binary(url, HttpMethod::PATCH, RestClientOptions {
            body: Some(body), headers, suspension_behavior: Some(SuspensionBehavior::Suspend),
        }).await?;
        self.ensure_latest_server_model(&response).await?;
        if !(200..300).contains(&response.status) {
            return Err(HttpError::from_http_response(response.status, &response.headers)?.into());
        }
        Ok(())
    }
}
