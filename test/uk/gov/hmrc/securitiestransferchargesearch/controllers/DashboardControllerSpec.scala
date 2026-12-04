/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.securitiestransferchargesearch.controllers

import org.apache.pekko.actor.ActorSystem
import org.apache.pekko.stream.Materializer
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.{reset, verifyNoInteractions, when}
import org.scalatest.{BeforeAndAfterAll, BeforeAndAfterEach}
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import play.api.Configuration
import play.api.libs.json.{JsValue, Json}
import play.api.mvc.{BodyParsers, Result}
import play.api.test.Helpers.*
import play.api.test.{FakeRequest, Helpers}
import uk.gov.hmrc.auth.core.{AuthConnector, Enrolment, EnrolmentIdentifier, Enrolments, MissingBearerToken}
import uk.gov.hmrc.auth.core.authorise.Predicate
import uk.gov.hmrc.auth.core.retrieve.Retrieval
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.securitiestransferchargesearch.config.AppConfig
import uk.gov.hmrc.securitiestransferchargesearch.controllers.actions.StcEntitledAction
import uk.gov.hmrc.securitiestransferchargesearch.models.*
import uk.gov.hmrc.securitiestransferchargesearch.services.DashboardService

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.{ExecutionContext, Future}

class DashboardControllerSpec extends AnyWordSpec with Matchers with MockitoSugar with ScalaFutures with BeforeAndAfterEach with BeforeAndAfterAll {

  private implicit val system: ActorSystem = ActorSystem("DashboardControllerSpec")
  private implicit val materializer: Materializer = Materializer.matFromSystem

  private val mockDashboardService = mock[DashboardService]

  override def beforeEach(): Unit = {
    super.beforeEach()
    reset(mockDashboardService)
  }
  override def afterAll(): Unit = {
    system.terminate()
    super.afterAll()
  }

  private val cc = Helpers.stubControllerComponents()
  
  private val appConfig = new AppConfig(Configuration.from(Map(
    "appName" -> "securities-transfer-charge-search",
    "microservice.services.etmp.url" -> "http://localhost",
    "microservice.search.recent-submissions.number-of-months" -> 18,
    "auth.stc-enrolment.key" -> "HMRC-STC-ORG",
    "auth.stc-enrolment.identifier" -> "STCID"
  )))

  private def stcEnrolments(stcId: String, state: String = "Activated"): Enrolments =
    Enrolments(Set(Enrolment("HMRC-STC-ORG", Seq(EnrolmentIdentifier("STCID", stcId)), state)))

  private def authConnectorFor(result: => Future[Enrolments]) = new AuthConnector {
    override def authorise[A](predicate: Predicate, retrieval: Retrieval[A])(implicit hc: HeaderCarrier, ec: ExecutionContext): Future[A] =
      result.asInstanceOf[Future[A]]
  }

  private def controllerFor(auth: AuthConnector) =
    new DashboardController(cc, mockDashboardService, new StcEntitledAction(auth, appConfig, new BodyParsers.Default(Helpers.stubPlayBodyParsers)))

  private val controller = controllerFor(authConnectorFor(Future.successful(stcEnrolments("XASTC0012345678"))))
  private val unauthorisedController = controllerFor(authConnectorFor(Future.failed(MissingBearerToken("Bearer token not supplied"))))

  private val stcId = "XASTC0012345678"
  private val testSubmissionId = "STC-123456789"

  private val sampleResponse = EtmpTransactionSummaryResponse(
    success = EtmpSuccessResponse(
      processingDate = "2026-09-14T09:30:47Z",
      transactionsCount = 0,
      message = None,
      transactionDetails = Some(Seq.empty),
      charges = Some(Seq.empty)
    )
  )

  "DashboardController" should {

    "return 401 Unauthorised if the user is not authenticated" in {
      val result: Future[Result] = unauthorisedController.getRecentTransactions(stcId)(FakeRequest())

      status(result) shouldBe UNAUTHORIZED
      (contentAsJson(result) \ "error").as[String] shouldBe "User is not authorised"
    }

    "return 403 Forbidden without calling the service when the caller is entitled to a different STC ID" in {
      val result = controllerFor(authConnectorFor(Future.successful(stcEnrolments("XASTC0000000000"))))
        .getRecentTransactions(stcId)(FakeRequest())

      status(result) shouldBe FORBIDDEN
      (contentAsJson(result) \ "error").as[String] shouldBe StcEntitledAction.NotEntitledMessage
      verifyNoInteractions(mockDashboardService)
    }

    "return 403 Forbidden when the STC enrolment is not activated" in {
      val result = controllerFor(authConnectorFor(Future.successful(stcEnrolments(stcId, "Inactive"))))
        .getRecentTransactions(stcId)(FakeRequest())

      status(result) shouldBe FORBIDDEN
    }

    "return 403 Forbidden when the caller has no STC enrolment" in {
      val result = controllerFor(authConnectorFor(Future.successful(Enrolments(Set.empty))))
        .getRecentTransactions(stcId)(FakeRequest())

      status(result) shouldBe FORBIDDEN
    }

    "return 200 OK when the caller holds several STC enrolments and the requested one is among them" in {
      when(mockDashboardService.getRecentTransactions(any())(using any()))
        .thenReturn(Future.successful(TransactionSummaryResult(sampleResponse, truncated = false)))

      // Every ordering of the enrolments must work, so try the requested ID in each position.
      Seq(Seq(stcId, "XASTC0000000001", "XASTC0000000002"), Seq("XASTC0000000001", stcId, "XASTC0000000002"), Seq("XASTC0000000001", "XASTC0000000002", stcId)).foreach { ids =>
        val enrolments = Enrolments(ids.map(id => Enrolment("HMRC-STC-ORG", Seq(EnrolmentIdentifier("STCID", id)), "Activated")).toSet)
        val result = controllerFor(authConnectorFor(Future.successful(enrolments))).getRecentTransactions(stcId)(FakeRequest())

        status(result) shouldBe OK
      }
    }

    "return 403 Forbidden when the caller holds several STC enrolments and none is the requested one" in {
      val enrolments = Enrolments(Seq("XASTC0000000001", "XASTC0000000002").map(id => Enrolment("HMRC-STC-ORG", Seq(EnrolmentIdentifier("STCID", id)), "Activated")).toSet)
      val result = controllerFor(authConnectorFor(Future.successful(enrolments))).getRecentTransactions(stcId)(FakeRequest())

      status(result) shouldBe FORBIDDEN
    }

    "check entitlement on every endpoint" in {
      val other = controllerFor(authConnectorFor(Future.successful(stcEnrolments("XASTC0000000000"))))

      Seq(
        other.getRecentTransactions(stcId)(FakeRequest()),
        other.getReadyToPayTransactions(stcId)(FakeRequest()),
        other.getOverdueTransactions(stcId)(FakeRequest()),
        other.getContingentTransactions(stcId)(FakeRequest()),
        other.getSubmissionSummary(stcId, testSubmissionId)(FakeRequest())
      ).foreach(result => status(result) shouldBe FORBIDDEN)
      verifyNoInteractions(mockDashboardService)
    }

    "getRecentTransactions" must {
      "return 200 OK and JSON when user is authorised and service returns data" in {
        when(mockDashboardService.getRecentTransactions(any())(using any()))
          .thenReturn(Future.successful(TransactionSummaryResult(sampleResponse, truncated = false)))

        val result: Future[Result] = controller.getRecentTransactions(stcId)(FakeRequest())

        status(result) shouldBe OK
        contentAsJson(result) shouldBe Json.toJson(sampleResponse)
      }

      "return 500 InternalServerError when service fails" in {
        when(mockDashboardService.getRecentTransactions(any())(using any()))
          .thenReturn(Future.failed(new RuntimeException("API Down")))

        val result: Future[Result] = controller.getRecentTransactions(stcId)(FakeRequest())

        status(result) shouldBe INTERNAL_SERVER_ERROR
        (contentAsJson(result) \ "error").as[String] shouldBe "Unable to retrieve transactions"
      }

      "return 206 Partial Content with the same body when ETMP truncated the response" in {
        when(mockDashboardService.getRecentTransactions(any())(using any()))
          .thenReturn(Future.successful(TransactionSummaryResult(sampleResponse, truncated = true)))

        val result = controller.getRecentTransactions(stcId)(FakeRequest())

        status(result) shouldBe PARTIAL_CONTENT
        contentAsJson(result) shouldBe Json.toJson(sampleResponse)
      }
    }

    "getReadyToPayTransactions" must {
      "return 200 OK and JSON on success" in {
        when(mockDashboardService.getReadyToPayTransactions(any())(using any()))
          .thenReturn(Future.successful(TransactionSummaryResult(sampleResponse, truncated = false)))

        val result = controller.getReadyToPayTransactions(stcId)(FakeRequest())
        status(result) shouldBe OK
      }
    }

    "getOverdueTransactions" must {
      "return 200 OK and JSON on success" in {
        when(mockDashboardService.getOverdueTransactions(any())(using any()))
          .thenReturn(Future.successful(TransactionSummaryResult(sampleResponse, truncated = false)))

        val result = controller.getOverdueTransactions(stcId)(FakeRequest())
        status(result) shouldBe OK
      }
    }

    "getContingentTransactions" must {
      "return 200 OK and JSON on success" in {
        when(mockDashboardService.getContingentTransactions(any())(using any()))
          .thenReturn(Future.successful(TransactionSummaryResult(sampleResponse, truncated = false)))

        val result = controller.getContingentTransactions(stcId)(FakeRequest())
        status(result) shouldBe OK
      }
    }

    "getSubmissionSummary" must {
      "return 200 OK and JSON on success" in {
        when(mockDashboardService.getSubmissionSummary(any(), any())(using any()))
          .thenReturn(Future.successful(TransactionSummaryResult(sampleResponse, truncated = false)))

        val result = controller.getSubmissionSummary(stcId, testSubmissionId)(FakeRequest())
        status(result) shouldBe OK
      }
    }

  }
}
